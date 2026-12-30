package io.qingye.scan;

import android.content.*;
import android.database.*;
import android.net.*;
import android.os.*;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;

public final class Files extends ContentProvider {
  static File dir(Context c) {
    File d = new File(c.getCacheDir(), "handoff");
    d.mkdirs();
    return d;
  }

  static Uri uri(File f) {
    return new Uri.Builder()
        .scheme("content")
        .authority("io.qingye.scan.files")
        .appendPath(f.getName())
        .build();
  }

  static String mime(String name) {
    if (name.endsWith(".jpg")) return "image/jpeg";
    if (name.endsWith(".pdf")) return "application/pdf";
    if (name.endsWith(".xlsx"))
      return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    if (name.endsWith(".docx"))
      return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    if (name.endsWith(".zip")) return "application/zip";
    return "text/plain";
  }

  File resolve(Uri u) {
    String s = u.getLastPathSegment();
    if (s == null
        || s.contains("/")
        || s.contains("\\")
        || s.startsWith(".")
        || u.getPathSegments().size() != 1) throw new SecurityException();
    return new File(dir(getContext()), s);
  }

  public boolean onCreate() {
    return true;
  }

  public String getType(Uri u) {
    return mime(resolve(u).getName());
  }

  public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    File f = resolve(u);
    int m = ParcelFileDescriptor.MODE_READ_ONLY;
    if (mode.contains("w")) {
      if (!f.getName().matches("camera-[a-f0-9-]+\\.jpg")) throw new SecurityException();
      m = ParcelFileDescriptor.parseMode(mode);
    }
    return ParcelFileDescriptor.open(f, m);
  }

  public Cursor query(Uri u, String[] cols, String s, String[] args, String order) {
    File f = resolve(u);
    if (cols == null) cols = new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
    MatrixCursor c = new MatrixCursor(cols);
    MatrixCursor.RowBuilder row = c.newRow();
    for (String field : cols) {
      if (field.equals(OpenableColumns.DISPLAY_NAME))
        row.add(f.getName().replaceFirst("^[0-9a-f]{8}_", ""));
      else if (field.equals(OpenableColumns.SIZE)) row.add(f.length());
      else row.add(null);
    }
    return c;
  }

  public Uri insert(Uri u, ContentValues c) {
    throw new UnsupportedOperationException();
  }

  public int update(Uri u, ContentValues c, String s, String[] a) {
    throw new UnsupportedOperationException();
  }

  public int delete(Uri u, String s, String[] a) {
    throw new UnsupportedOperationException();
  }
}
