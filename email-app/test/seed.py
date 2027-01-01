"""Puts a few sample messages into the pretend mail server (GreenMail) that the emulator test uses."""
import smtplib, time
from email.message import EmailMessage

def send(frm, to, subject, text, html=None, attach=None):
    m = EmailMessage()
    m['From'] = frm; m['To'] = to; m['Subject'] = subject
    m.set_content(text)
    if html: m.add_alternative(html, subtype='html')
    if attach: m.add_attachment(attach[1], maintype='application', subtype='pdf', filename=attach[0])
    with smtplib.SMTP('127.0.0.1', 3025) as s: s.send_message(m)
    time.sleep(0.3)

J = 'josh@test.local'; W = 'work@test.local'
send('GitHub <noreply@test.local>', J, 'New release published', 'A new release is ready to download.\nhttps://example.com/release')
send('Leavenworth USD <school@test.local>', J, 'Early dismissal Friday', 'Classes end at 1 PM before winter break.',
     html='<div style="background:#ffffff;color:#222;padding:12px"><h2>Early dismissal</h2><p>Classes end at <b>1 PM</b> before winter break.</p></div>')
send('BCBS of Kansas <plans@test.local>', J, 'Your plan documents', 'Your 2027 plan summary is attached.', attach=('plan-summary.pdf', b'%PDF-1.4\n% sample\n'))
send('Nicole <nicole@test.local>', J, 'Dinner tonight?', 'Want to try the new place downtown?\n\nLet me know by 5.')
send('Morgan Lee <morgan@test.local>', W, 'Schedule for the week of January 4', "Tuesday's group moved to 2 PM.")
send('Front Desk <desk@test.local>', W, 'Holiday hours', 'The office closes at noon on Dec 24.')
print('seeded')
