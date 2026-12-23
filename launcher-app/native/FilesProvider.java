package io.github.jwillhub.tiles;

import androidx.core.content.FileProvider;

// Shares a backup file and hands a downloaded update to Android's installer (its own class so it doesn't clash with Capacitor's)
public class FilesProvider extends FileProvider {}
