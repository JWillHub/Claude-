package io.github.jwillhub.mail;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Html;
import android.util.Base64;

import com.sun.mail.imap.IMAPFolder;
import com.sun.mail.imap.IMAPStore;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.activation.DataHandler;
import javax.mail.Address;
import javax.mail.AuthenticationFailedException;
import javax.mail.FetchProfile;
import javax.mail.Flags;
import javax.mail.Folder;
import javax.mail.FolderClosedException;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.Multipart;
import javax.mail.Part;
import javax.mail.Session;
import javax.mail.StoreClosedException;
import javax.mail.Transport;
import javax.mail.UIDFolder;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeBodyPart;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;
import javax.mail.internet.MimeUtility;
import javax.mail.search.BodyTerm;
import javax.mail.search.FromStringTerm;
import javax.mail.search.OrTerm;
import javax.mail.search.RecipientStringTerm;
import javax.mail.search.SearchTerm;
import javax.mail.search.SubjectTerm;
import javax.mail.util.ByteArrayDataSource;

/**
 * Talks to one account's mail server (IMAP to read, SMTP to send). Each profile has its own connection and its own
 * worker thread, so Gmail and Outlook never wait on each other.
 */
final class Mail {
    static final String INBOX = "INBOX", SENT = "SENT", TRASH = "TRASH";

    interface Cb<T> { void done(T value, Exception error); }

    private static final Map<String, Mail> CLIENTS = new HashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static synchronized Mail of(Context c, Account a) {
        Mail m = CLIENTS.get(a.id);
        if (m == null || !m.a.email.equals(a.email) || !m.a.secret.equals(a.secret) || !m.a.imapHost.equals(a.imapHost)) {
            if (m != null) m.shutdown();
            m = new Mail(c.getApplicationContext(), a);
            CLIENTS.put(a.id, m);
        }
        return m;
    }

    static synchronized void drop(String id) {
        Mail m = CLIENTS.remove(id);
        if (m != null) m.shutdown();
    }

    final Account a;
    private final Context ctx;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mail");
        t.setContextClassLoader(Mail.class.getClassLoader());
        return t;
    });
    private final Session session;
    private IMAPStore store;
    private final Map<String, IMAPFolder> open = new HashMap<>();
    private final Map<String, String> roles = new HashMap<>();
    /** previews already read, by folder + uid, so each one is fetched once */
    private final Map<String, String> previews = Collections.synchronizedMap(new LinkedHashMap<String, String>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 2000; }
    });

    private Mail(Context c, Account a) {
        this.ctx = c;
        this.a = a;
        Properties p = new Properties();
        String ip = a.imapSsl ? "imaps" : "imap";
        p.put("mail.store.protocol", ip);
        p.put("mail." + ip + ".connectiontimeout", "20000");
        p.put("mail." + ip + ".timeout", "40000");
        p.put("mail." + ip + ".peek", "true");
        p.put("mail." + ip + ".partialfetch", "true");
        p.put("mail." + ip + ".fetchsize", "32768");
        if (a.imapSsl) p.put("mail." + ip + ".ssl.checkserveridentity", "true");
        if (a.oauth) p.put("mail." + ip + ".auth.mechanisms", "XOAUTH2");
        String sp = a.smtpSsl ? "smtps" : "smtp";
        p.put("mail." + sp + ".host", a.smtpHost);
        p.put("mail." + sp + ".port", String.valueOf(a.smtpPort));
        p.put("mail." + sp + ".auth", "true");
        p.put("mail." + sp + ".connectiontimeout", "20000");
        p.put("mail." + sp + ".timeout", "60000");
        if (a.smtpStartTls) { p.put("mail.smtp.starttls.enable", "true"); p.put("mail.smtp.starttls.required", "true"); }
        if (a.smtpSsl || a.smtpStartTls) p.put("mail." + sp + ".ssl.checkserveridentity", "true");
        if (a.oauth) p.put("mail." + sp + ".auth.mechanisms", "XOAUTH2");
        session = Session.getInstance(p);
    }

    private void shutdown() {
        io.execute(this::closeAll);
        io.shutdown();
    }

    /** runs work on this profile's thread and hands the answer back on the main thread */
    <T> void run(Callable<T> work, Cb<T> cb) {
        try {
            io.execute(() -> {
                T v = null; Exception err = null;
                try { v = retry(work); } catch (Exception e) { err = e; }
                final T fv = v; final Exception fe = err;
                if (cb != null) MAIN.post(() -> cb.done(fv, fe));
            });
        } catch (Exception e) {
            if (cb != null) MAIN.post(() -> cb.done(null, e));
        }
    }

    /** runs work right here, on the caller's thread (used by the background check) */
    <T> T now(Callable<T> work) throws Exception {
        return io.submit(() -> retry(work)).get();
    }

    private <T> T retry(Callable<T> work) throws Exception {
        try {
            return work.call();
        } catch (FolderClosedException | StoreClosedException | IllegalStateException e) {
            closeAll();
            return work.call();
        } catch (MessagingException e) {
            if (e instanceof AuthenticationFailedException) { closeAll(); if (a.oauth) Ms.forget(); throw e; }
            closeAll();
            return work.call();
        }
    }

    private String pass() throws Exception { return a.oauth ? Ms.accessToken(ctx, a) : a.secret; }

    private IMAPStore store() throws Exception {
        if (store != null && store.isConnected()) return store;
        closeAll();
        IMAPStore s = (IMAPStore) session.getStore(a.imapSsl ? "imaps" : "imap");
        s.connect(a.imapHost, a.imapPort, a.email, pass());
        store = s;
        return s;
    }

    private void closeAll() {
        for (IMAPFolder f : open.values()) try { if (f.isOpen()) f.close(false); } catch (Exception ignored) { }
        open.clear();
        try { if (store != null) store.close(); } catch (Exception ignored) { }
        store = null;
    }

    /** INBOX, SENT or TRASH, turned into this server's real folder name */
    private String real(String role) throws Exception {
        if (INBOX.equals(role)) return "INBOX";
        String n = roles.get(role);
        if (n != null) return n;
        String want = SENT.equals(role) ? "\\Sent" : "\\Trash";
        String[] guesses = SENT.equals(role) ? new String[]{"Sent", "Sent Items", "Sent Mail", "[Gmail]/Sent Mail"} : new String[]{"Trash", "Deleted", "Deleted Items", "[Gmail]/Trash", "Bin", "[Gmail]/Bin"};
        Folder[] all = store().getDefaultFolder().list("*");
        String byName = null;
        for (Folder f : all) {
            if (!(f instanceof IMAPFolder)) continue;
            String[] attrs = ((IMAPFolder) f).getAttributes();
            if (attrs != null) for (String at : attrs) if (want.equalsIgnoreCase(at)) n = f.getFullName();
            if (byName == null) for (String g : guesses) if (g.equalsIgnoreCase(f.getFullName())) byName = f.getFullName();
        }
        if (n == null) n = byName;
        if (n == null) {
            n = guesses[0];
            Folder f = store().getFolder(n);
            if (!f.exists()) f.create(Folder.HOLDS_MESSAGES);
        }
        roles.put(role, n);
        return n;
    }

    private IMAPFolder folder(String role) throws Exception {
        IMAPFolder f = open.get(role);
        if (f != null && f.isOpen()) return f;
        f = (IMAPFolder) store().getFolder(real(role));
        f.open(Folder.READ_WRITE);
        open.put(role, f);
        return f;
    }

    // ---------------------------------------------------------------- reading

    static final class Page {
        List<Msg> list = new ArrayList<>();
        int unread;
        boolean more;
    }

    /** the newest messages, or the next older batch when before is a uid */
    Page list(String role, int count, long before) throws Exception {
        IMAPFolder f = folder(role);
        Page p = new Page();
        int end = f.getMessageCount();
        if (before > 0) {
            Message m = f.getMessageByUID(before);
            end = m == null ? 0 : m.getMessageNumber() - 1;
        }
        if (end >= 1) {
            int start = Math.max(1, end - count + 1);
            Message[] ms = f.getMessages(start, end);
            fetchHeads(f, ms);
            for (int i = ms.length - 1; i >= 0; i--) p.list.add(row(f, ms[i]));
            p.more = start > 1;
        }
        p.unread = INBOX.equals(role) ? f.getUnreadMessageCount() : folder(INBOX).getUnreadMessageCount();
        return p;
    }

    int unread() throws Exception { return folder(INBOX).getUnreadMessageCount(); }

    private void fetchHeads(IMAPFolder f, Message[] ms) throws MessagingException {
        FetchProfile fp = new FetchProfile();
        fp.add(FetchProfile.Item.ENVELOPE);
        fp.add(FetchProfile.Item.FLAGS);
        fp.add(FetchProfile.Item.CONTENT_INFO);
        fp.add(UIDFolder.FetchProfileItem.UID);
        f.fetch(ms, fp);
    }

    private Msg row(IMAPFolder f, Message m) throws MessagingException {
        Msg r = new Msg();
        r.uid = f.getUID(m);
        Address[] from = m.getFrom();
        if (from != null && from.length > 0) {
            if (from[0] instanceof InternetAddress) {
                InternetAddress ia = (InternetAddress) from[0];
                r.fromName = ia.getPersonal() == null ? "" : ia.getPersonal();
                r.fromAddr = ia.getAddress() == null ? "" : ia.getAddress();
            } else r.fromAddr = from[0].toString();
        }
        r.subject = m.getSubject() == null ? "" : m.getSubject();
        Date d = m.getReceivedDate() != null ? m.getReceivedDate() : m.getSentDate();
        r.date = d == null ? 0 : d.getTime();
        r.seen = m.isSet(Flags.Flag.SEEN);
        try { r.attach = m.isMimeType("multipart/mixed"); } catch (Exception ignored) { }
        String pv = previews.get(f.getFullName() + ":" + r.uid);
        if (pv != null) r.preview = pv;
        return r;
    }

    /** reads the first lines of each message that has no preview yet; returns uid -> preview */
    Map<Long, String> previews(String role, List<Long> uids) throws Exception {
        IMAPFolder f = folder(role);
        Map<Long, String> out = new HashMap<>();
        for (long uid : uids) {
            String key = f.getFullName() + ":" + uid;
            String pv = previews.get(key);
            if (pv == null) {
                Message m = f.getMessageByUID(uid);
                if (m == null) continue;
                try { pv = preview(m); } catch (Exception e) { pv = ""; }
                previews.put(key, pv);
            }
            out.put(uid, pv);
        }
        return out;
    }

    void rememberPreview(String role, long uid, String pv) {
        try { previews.put(real(role) + ":" + uid, pv); } catch (Exception ignored) { }
    }

    private static String preview(Part p) throws Exception {
        Part t = firstText(p, "text/plain");
        String s;
        if (t != null) s = readText(t, 1500);
        else {
            Part h = firstText(p, "text/html");
            if (h == null) return "";
            s = htmlToText(readText(h, 6000));
        }
        s = s.replaceAll("(?m)^>.*$", " ").replaceAll("\\s+", " ").trim();
        return s.length() > 160 ? s.substring(0, 160) : s;
    }

    private static Part firstText(Part p, String type) throws Exception {
        if (p.isMimeType("multipart/*")) {
            Multipart mp = (Multipart) p.getContent();
            for (int i = 0; i < mp.getCount(); i++) { Part x = firstText(mp.getBodyPart(i), type); if (x != null) return x; }
            return null;
        }
        if (p.isMimeType(type) && !Part.ATTACHMENT.equalsIgnoreCase(p.getDisposition())) return p;
        return null;
    }

    private static String readText(Part p, int max) throws Exception {
        String cs = "UTF-8";
        try {
            String ct = p.getContentType();
            Matcher m = Pattern.compile("charset=\"?([^\";\\s]+)", Pattern.CASE_INSENSITIVE).matcher(ct == null ? "" : ct);
            if (m.find()) cs = MimeUtility.javaCharset(m.group(1));
        } catch (Exception ignored) { }
        try (InputStream in = p.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) { b.write(buf, 0, n); if (max > 0 && b.size() >= max * 2) break; }
            String s;
            try { s = b.toString(cs); } catch (Exception e) { s = b.toString("UTF-8"); }
            return max > 0 && s.length() > max ? s.substring(0, max) : s;
        }
    }

    static String htmlToText(String html) {
        String s = html.replaceAll("(?is)<(style|script|head)[^>]*>.*?</\\1>", " ");
        return Html.fromHtml(s, Html.FROM_HTML_MODE_COMPACT).toString().replace('\uFFFC', ' ');
    }

    static final class Attachment {
        String name, type, path;
        long size;
    }

    static final class Full {
        long uid;
        String role;
        String subject = "", fromName = "", fromAddr = "", to = "", cc = "", replyTo = "", messageId = "", references = "";
        long date;
        String html, text;
        List<Attachment> files = new ArrayList<>();
        Map<String, String> inline = new HashMap<>();   // content id -> part path
        String page;   // the body ready for the web view

        String who() { return fromName.isEmpty() ? fromAddr : fromName; }

        String plain() {
            if (text != null && !text.trim().isEmpty()) return text;
            if (html != null) return htmlToText(html);
            return "";
        }
    }

    /** opens one message in full and marks it read */
    Full open(String role, long uid) throws Exception {
        IMAPFolder f = folder(role);
        MimeMessage m = (MimeMessage) f.getMessageByUID(uid);
        if (m == null) throw new Exception("This message isn't there any more.");
        Full x = new Full();
        x.uid = uid;
        x.role = role;
        Address[] from = m.getFrom();
        if (from != null && from.length > 0 && from[0] instanceof InternetAddress) {
            InternetAddress ia = (InternetAddress) from[0];
            x.fromName = ia.getPersonal() == null ? "" : ia.getPersonal();
            x.fromAddr = ia.getAddress() == null ? "" : ia.getAddress();
        }
        x.subject = m.getSubject() == null ? "" : m.getSubject();
        Date d = m.getReceivedDate() != null ? m.getReceivedDate() : m.getSentDate();
        x.date = d == null ? 0 : d.getTime();
        x.to = list(m.getRecipients(Message.RecipientType.TO));
        x.cc = list(m.getRecipients(Message.RecipientType.CC));
        Address[] rt = m.getReplyTo();
        x.replyTo = rt != null && rt.length > 0 && rt[0] instanceof InternetAddress ? ((InternetAddress) rt[0]).getAddress() : x.fromAddr;
        x.messageId = m.getMessageID() == null ? "" : m.getMessageID();
        String[] refs = m.getHeader("References");
        x.references = refs != null && refs.length > 0 ? refs[0] : "";
        walk(m, "", x);
        x.page = page(m, x);
        if (!m.isSet(Flags.Flag.SEEN)) m.setFlag(Flags.Flag.SEEN, true);
        String pv = x.plain().replaceAll("\\s+", " ").trim();
        previews.put(f.getFullName() + ":" + uid, pv.length() > 160 ? pv.substring(0, 160) : pv);
        return x;
    }

    private static String list(Address[] as) {
        if (as == null) return "";
        StringBuilder b = new StringBuilder();
        for (Address ad : as) {
            if (b.length() > 0) b.append(", ");
            b.append(ad instanceof InternetAddress ? ((InternetAddress) ad).toUnicodeString() : ad.toString());
        }
        return b.toString();
    }

    private void walk(Part p, String path, Full x) throws Exception {
        if (p.isMimeType("multipart/*")) {
            Multipart mp = (Multipart) p.getContent();
            for (int i = 0; i < mp.getCount(); i++) walk(mp.getBodyPart(i), path.isEmpty() ? String.valueOf(i) : path + "." + i, x);
            return;
        }
        String disp = p.getDisposition();
        String name = null;
        try { name = p.getFileName(); if (name != null) name = MimeUtility.decodeText(name); } catch (Exception ignored) { }
        String cid = p instanceof MimeBodyPart ? ((MimeBodyPart) p).getContentID() : null;
        boolean attachment = Part.ATTACHMENT.equalsIgnoreCase(disp) || p.isMimeType("message/rfc822")
                || (name != null && !p.isMimeType("text/plain") && !p.isMimeType("text/html"));
        if (cid != null && p.isMimeType("image/*") && !Part.ATTACHMENT.equalsIgnoreCase(disp)) {
            x.inline.put(cid.replaceAll("[<>]", ""), path);
            return;
        }
        if (attachment) {
            Attachment at = new Attachment();
            at.name = name == null ? (p.isMimeType("message/rfc822") ? "message.eml" : "attachment") : name;
            String ct = p.getContentType();
            at.type = ct == null ? "application/octet-stream" : ct.split(";")[0].trim().toLowerCase(Locale.US);
            at.size = Math.max(0, p.getSize());
            at.path = path;
            x.files.add(at);
            return;
        }
        if (p.isMimeType("text/html") && x.html == null) x.html = readText(p, 0);
        else if (p.isMimeType("text/plain") && x.text == null) x.text = readText(p, 0);
    }

    private Part part(Part p, String path) throws Exception {
        if (path.isEmpty()) return p;
        for (String s : path.split("\\.")) {
            Multipart mp = (Multipart) p.getContent();
            p = mp.getBodyPart(Integer.parseInt(s));
        }
        return p;
    }

    private String page(Part m, Full x) throws Exception {
        String body;
        if (x.html != null) {
            body = x.html;
            for (Map.Entry<String, String> e : x.inline.entrySet()) {
                String key = "cid:" + e.getKey();
                if (!body.contains(key)) continue;
                Part img = part(m, e.getValue());
                if (img.getSize() > 4_000_000) continue;
                byte[] bytes = bytes(img.getInputStream());
                String ct = img.getContentType().split(";")[0].trim();
                body = body.replace(key, "data:" + ct + ";base64," + Base64.encodeToString(bytes, Base64.NO_WRAP));
            }
            return "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                    + "<style>body{margin:0;padding:14px 4px 90px;font-family:sans-serif;word-wrap:break-word;overflow-wrap:anywhere}"
                    + "img{max-width:100%;height:auto}table{max-width:100%}a{color:#7fb4ff}</style></head><body>" + body + "</body></html>";
        }
        String t = x.text == null ? "" : x.text;
        String esc = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        esc = esc.replaceAll("(https?://[^\\s<]+)", "<a href=\"$1\">$1</a>");
        return "<!doctype html><html><head><meta name=color-scheme content=dark><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<style>@font-face{font-family:M;src:url('file:///android_asset/manrope.ttf')}"
                + "html,body{background:transparent;color:#eef2fa}body{margin:0;padding:14px 4px 90px;font:500 16px/1.55 M,sans-serif;white-space:pre-wrap;"
                + "word-wrap:break-word;overflow-wrap:anywhere}a{color:#7fb4ff}</style></head><body>" + esc + "</body></html>";
    }

    private static byte[] bytes(InputStream in) throws Exception {
        try (InputStream i = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n;
            while ((n = i.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }

    /** saves an attachment into the phone's Downloads folder and returns where it went */
    Uri save(String role, long uid, Attachment at) throws Exception {
        IMAPFolder f = folder(role);
        Message m = f.getMessageByUID(uid);
        if (m == null) throw new Exception("This message isn't there any more.");
        Part p = part(m, at.path);
        ContentResolver cr = ctx.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, at.name.replaceAll("[\\\\/:*?\"<>|]", "_"));
        v.put(MediaStore.Downloads.MIME_TYPE, at.type);
        v.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new Exception("Couldn't make a file in Downloads.");
        try (InputStream in = p.getInputStream(); OutputStream out = cr.openOutputStream(uri)) {
            byte[] buf = new byte[32768]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        v.clear();
        v.put(MediaStore.Downloads.IS_PENDING, 0);
        cr.update(uri, v, null, null);
        return uri;
    }

    // ---------------------------------------------------------------- changing

    void setSeen(String role, long uid, boolean seen) throws Exception {
        Message m = folder(role).getMessageByUID(uid);
        if (m != null) m.setFlag(Flags.Flag.SEEN, seen);
    }

    /** moves a message to the trash; in the trash itself it deletes it for good */
    void delete(String role, long uid) throws Exception {
        IMAPFolder f = folder(role);
        Message m = f.getMessageByUID(uid);
        if (m == null) return;
        if (TRASH.equals(role)) {
            m.setFlag(Flags.Flag.DELETED, true);
            f.expunge(new Message[]{m});
            return;
        }
        Folder trash = store().getFolder(real(TRASH));
        if (store().hasCapability("MOVE")) {
            f.moveMessages(new Message[]{m}, trash);
        } else {
            f.copyMessages(new Message[]{m}, trash);
            m.setFlag(Flags.Flag.DELETED, true);
            if (store().hasCapability("UIDPLUS")) f.expunge(new Message[]{m}); else f.expunge();
        }
    }

    Page search(String role, String q) throws Exception {
        IMAPFolder f = folder(role);
        SearchTerm t = new OrTerm(new SearchTerm[]{
                new FromStringTerm(q), new SubjectTerm(q), new BodyTerm(q),
                new RecipientStringTerm(Message.RecipientType.TO, q)});
        Message[] found = f.search(t);
        Page p = new Page();
        if (found.length > 80) found = Arrays.copyOfRange(found, found.length - 80, found.length);
        fetchHeads(f, found);
        for (int i = found.length - 1; i >= 0; i--) p.list.add(row(f, found[i]));
        p.list.sort((x, y) -> Long.compare(y.date, x.date));
        return p;
    }

    /** messages newer than a uid that are still unread, for the new-mail note */
    List<Msg> newSince(long uid) throws Exception {
        IMAPFolder f = folder(INBOX);
        List<Msg> out = new ArrayList<>();
        Message[] ms = f.getMessagesByUID(uid + 1, UIDFolder.LASTUID);
        if (ms.length > 30) ms = Arrays.copyOfRange(ms, ms.length - 30, ms.length);
        fetchHeads(f, ms);
        for (Message m : ms) {
            if (m == null) continue;
            Msg r = row(f, m);
            if (r.uid > uid && !r.seen) out.add(r);
        }
        return out;
    }

    long lastUid() throws Exception {
        IMAPFolder f = folder(INBOX);
        long next = f.getUIDNext();
        if (next > 0) return next - 1;
        int n = f.getMessageCount();
        return n == 0 ? 0 : f.getUID(f.getMessage(n));
    }

    // ---------------------------------------------------------------- sending

    static final class Outgoing {
        String to = "", cc = "", bcc = "", subject = "", body = "";
        String inReplyTo = "", references = "";
        List<Uri> files = new ArrayList<>();
        /** when forwarding: the original message's folder, uid and the attachments to carry along */
        String fwdRole;
        long fwdUid;
        List<Attachment> fwdFiles = new ArrayList<>();
    }

    void send(Outgoing o) throws Exception {
        MimeMessage m = new MimeMessage(session);
        m.setFrom(new InternetAddress(a.email, a.name == null || a.name.isEmpty() ? null : a.name, "UTF-8"));
        m.setRecipients(Message.RecipientType.TO, InternetAddress.parse(o.to.replace(';', ','), false));
        if (!o.cc.trim().isEmpty()) m.setRecipients(Message.RecipientType.CC, InternetAddress.parse(o.cc.replace(';', ','), false));
        if (!o.bcc.trim().isEmpty()) m.setRecipients(Message.RecipientType.BCC, InternetAddress.parse(o.bcc.replace(';', ','), false));
        m.setSubject(o.subject, "UTF-8");
        m.setSentDate(new Date());
        if (!o.inReplyTo.isEmpty()) {
            m.setHeader("In-Reply-To", o.inReplyTo);
            m.setHeader("References", (o.references.isEmpty() ? "" : o.references + " ") + o.inReplyTo);
        }
        boolean hasFiles = !o.files.isEmpty() || (o.fwdUid > 0 && !o.fwdFiles.isEmpty());
        if (!hasFiles) {
            m.setText(o.body, "UTF-8");
        } else {
            MimeMultipart mp = new MimeMultipart("mixed");
            MimeBodyPart text = new MimeBodyPart();
            text.setText(o.body, "UTF-8");
            mp.addBodyPart(text);
            ContentResolver cr = ctx.getContentResolver();
            for (Uri u : o.files) {
                String type = cr.getType(u);
                if (type == null) type = "application/octet-stream";
                MimeBodyPart bp = new MimeBodyPart();
                bp.setDataHandler(new DataHandler(new ByteArrayDataSource(bytes(cr.openInputStream(u)), type)));
                bp.setFileName(MimeUtility.encodeText(fileName(ctx, u), "UTF-8", null));
                bp.setDisposition(Part.ATTACHMENT);
                mp.addBodyPart(bp);
            }
            if (o.fwdUid > 0 && !o.fwdFiles.isEmpty()) {
                Message orig = folder(o.fwdRole).getMessageByUID(o.fwdUid);
                if (orig != null) for (Attachment at : o.fwdFiles) {
                    Part src = part(orig, at.path);
                    MimeBodyPart bp = new MimeBodyPart();
                    bp.setDataHandler(new DataHandler(new ByteArrayDataSource(bytes(src.getInputStream()), at.type)));
                    bp.setFileName(MimeUtility.encodeText(at.name, "UTF-8", null));
                    bp.setDisposition(Part.ATTACHMENT);
                    mp.addBodyPart(bp);
                }
            }
            m.setContent(mp);
        }
        m.saveChanges();
        Transport t = session.getTransport(a.smtpSsl ? "smtps" : "smtp");
        try {
            t.connect(a.smtpHost, a.smtpPort, a.email, pass());
            t.sendMessage(m, m.getAllRecipients());
        } finally {
            try { t.close(); } catch (Exception ignored) { }
        }
        // Gmail and Outlook keep their own copy in Sent. Other servers (the test one) get a copy here.
        if (!"imap.gmail.com".equals(a.imapHost) && !a.oauth) {
            try {
                m.setFlag(Flags.Flag.SEEN, true);
                folder(SENT).appendMessages(new Message[]{m});
            } catch (Exception ignored) { }
        }
    }

    static String fileName(Context c, Uri u) {
        try (Cursor cur = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) { String n = cur.getString(0); if (n != null) return n; }
        } catch (Exception ignored) { }
        String s = u.getLastPathSegment();
        return s == null ? "file" : s;
    }

    static long fileSize(Context c, Uri u) {
        try (Cursor cur = c.getContentResolver().query(u, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getLong(0);
        } catch (Exception ignored) { }
        return -1;
    }

    /** checks the account works: signs in to IMAP, opens the inbox and signs in to SMTP */
    void test() throws Exception {
        folder(INBOX).getMessageCount();
        Transport t = session.getTransport(a.smtpSsl ? "smtps" : "smtp");
        try { t.connect(a.smtpHost, a.smtpPort, a.email, pass()); } finally { try { t.close(); } catch (Exception ignored) { } }
    }

    // ---------------------------------------------------------------- words for errors

    static String explain(Account a, Exception e) {
        Throwable t = e;
        while (t != null) {
            if (t instanceof UnknownHostException || t instanceof ConnectException) return "No internet right now. Check your connection and try again.";
            if (t instanceof SocketTimeoutException) return "The mail server took too long to answer. Try again in a moment.";
            if (t instanceof AuthenticationFailedException) {
                if (a != null && Account.GMAIL.equals(a.id) && "imap.gmail.com".equals(a.imapHost))
                    return "Gmail didn't accept the sign-in. Check the email address, and make sure you pasted an app password (16 letters), not your normal Google password.";
                if (a != null && a.oauth)
                    return "Outlook didn't accept the sign-in. Sign out of Outlook in Settings and sign in again.";
                return "The mail server didn't accept the sign-in.";
            }
            t = t.getCause();
        }
        String m = e.getMessage();
        return m == null || m.isEmpty() ? "Something went wrong (" + e.getClass().getSimpleName() + ")." : m;
    }

    static String when(long t) {
        if (t <= 0) return "";
        java.util.Calendar now = java.util.Calendar.getInstance(), d = java.util.Calendar.getInstance();
        d.setTimeInMillis(t);
        long days = (startOfDay(now) - startOfDay(d)) / 86_400_000L;
        if (days <= 0) return new SimpleDateFormat("h:mm a", Locale.US).format(new Date(t));
        if (days == 1) return "Yesterday";
        if (days < 7) return new SimpleDateFormat("EEE", Locale.US).format(new Date(t));
        if (now.get(java.util.Calendar.YEAR) == d.get(java.util.Calendar.YEAR)) return new SimpleDateFormat("MMM d", Locale.US).format(new Date(t));
        return new SimpleDateFormat("M/d/yy", Locale.US).format(new Date(t));
    }

    static String full(long t) {
        return t <= 0 ? "" : new SimpleDateFormat("EEE, MMM d, yyyy 'at' h:mm a", Locale.US).format(new Date(t));
    }

    private static long startOfDay(java.util.Calendar c) {
        java.util.Calendar x = (java.util.Calendar) c.clone();
        x.set(java.util.Calendar.HOUR_OF_DAY, 0); x.set(java.util.Calendar.MINUTE, 0); x.set(java.util.Calendar.SECOND, 0); x.set(java.util.Calendar.MILLISECOND, 0);
        return x.getTimeInMillis();
    }
}
