package com.voidmsg.android;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.List;

public final class BlobProvider extends ContentProvider {
  static Uri uri(File f, String name, String mime) {
    return new Uri.Builder()
        .scheme("content")
        .authority("com.voidmsg.android.files")
        .appendPath(f.getName())
        .appendPath(name)
        .appendQueryParameter("type", mime)
        .build();
  }

  private File resolve(Uri u) throws FileNotFoundException {
    List<String> s = u.getPathSegments();
    if (s.size() != 2 || !s.get(0).matches("[A-Za-z0-9_-]{43}\\.[a-f0-9]{32}"))
      throw new FileNotFoundException();
    File file = new File(new File(Core.root(getContext()), "blobs"), s.get(0));
    if (!file.isFile()) throw new FileNotFoundException();
    return file;
  }

  @Override
  public boolean onCreate() {
    return true;
  }

  @Override
  public String getType(Uri u) {
    String type = u.getQueryParameter("type");
    return type == null ? "application/octet-stream" : type;
  }

  @Override
  public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new FileNotFoundException();
    return ParcelFileDescriptor.open(resolve(u), ParcelFileDescriptor.MODE_READ_ONLY);
  }

  @Override
  public Cursor query(Uri u, String[] cols, String sel, String[] args, String sort) {
    if (cols == null) cols = new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
    MatrixCursor c = new MatrixCursor(cols);
    try {
      File f = resolve(u);
      MatrixCursor.RowBuilder b = c.newRow();
      for (String col : cols)
        b.add(
            OpenableColumns.SIZE.equals(col)
                ? f.length()
                : OpenableColumns.DISPLAY_NAME.equals(col) ? u.getLastPathSegment() : null);
    } catch (FileNotFoundException ignored) {
    }
    return c;
  }

  @Override
  public Uri insert(Uri u, ContentValues v) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int update(Uri u, ContentValues v, String s, String[] a) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int delete(Uri u, String s, String[] a) {
    throw new UnsupportedOperationException();
  }
}
