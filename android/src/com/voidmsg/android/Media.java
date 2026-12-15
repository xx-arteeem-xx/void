package com.voidmsg.android;

import static android.view.ViewGroup.LayoutParams.*;
import static com.voidmsg.android.Art.*;
import static com.voidmsg.android.Core.*;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.location.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class Media {
  private static final int PICK = 20, SAVE = 21, AUDIO = 22, PLACE = 23;
  private static final long LIMIT = 512L * 1024 * 1024;
  private final MainActivity a;
  private final Art art;
  private final ContentResolver resolver;
  private String pendingPeer, pendingKind, exportPath, voicePeer, placePeer, playing;
  private final SharedPreferences pending;
  private MediaRecorder recorder;
  private MediaPlayer player;
  private File recording;
  private LocationListener listener;
  private final LocationManager locations;
  private final Runnable timeout = this::locationTimeout;
  private final ExecutorService previews = Executors.newSingleThreadExecutor();
  private final LruCache<String, Bitmap> images =
      new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        protected int sizeOf(String key, Bitmap image) {
          return image.getAllocationByteCount();
        }
      };

  Media(MainActivity activity) {
    a = activity;
    art = a.art;
    resolver = a.getContentResolver();
    locations = a.getSystemService(LocationManager.class);
    pending = a.getSharedPreferences("media", 0);
    pendingPeer = pending.getString("peer", "");
    pendingKind = pending.getString("kind", "");
    exportPath = pending.getString("path", "");
    voicePeer = pending.getString("voice", "");
    placePeer = pending.getString("location", "");
  }

  void persist() {
    pending
        .edit()
        .putString("peer", pendingPeer)
        .putString("kind", pendingKind)
        .putString("path", exportPath)
        .putString("voice", voicePeer)
        .putString("location", placePeer)
        .apply();
  }

  void pick(String peer, String kind) {
    pendingPeer = peer;
    pendingKind = kind;
    persist();
    String type = kind.equals("photo") ? "image/*" : kind.equals("video") ? "video/*" : "*/*";
    Intent i =
        new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE);
    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    try {
      a.startActivityForResult(i, PICK);
    } catch (ActivityNotFoundException e) {
      a.toast("Установите файловый менеджер");
    }
  }

  private static String safeType(String value) {
    return value != null && value.matches("[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+")
        ? value
        : "application/octet-stream";
  }

  private static String safeName(String value) {
    String name =
        value == null
            ? ""
            : value.replaceAll("[/\\\\\\p{Cntrl}\\u202A-\\u202E\\u2066-\\u2069]", "_").trim();
    if (name.isEmpty() || name.equals(".") || name.equals("..")) return "Файл";
    return name.length() > 120 ? name.substring(0, 120) : name;
  }

  private Uri uri(JSONObject m) {
    return BlobProvider.uri(
        new File(m.optString("path")),
        safeName(m.optString("file")),
        safeType(m.optString("mime")));
  }

  void open(JSONObject m, boolean share) {
    Uri u = uri(m);
    Intent i;
    if (share) {
      i =
          new Intent(Intent.ACTION_SEND)
              .setType(safeType(m.optString("mime")))
              .putExtra(Intent.EXTRA_STREAM, u);
      i.setClipData(ClipData.newRawUri("VOID", u));
    } else i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, safeType(m.optString("mime")));
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try {
      a.startActivity(Intent.createChooser(i, share ? "Поделиться" : "Открыть файл"));
    } catch (ActivityNotFoundException e) {
      save(m);
    }
  }

  void save(JSONObject m) {
    exportPath = m.optString("path");
    persist();
    Intent i =
        new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .setType(safeType(m.optString("mime")))
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE, safeName(m.optString("file")));
    try {
      a.startActivityForResult(i, SAVE);
    } catch (ActivityNotFoundException e) {
      a.toast("Нет приложения для сохранения файлов");
    }
  }

  void result(int request, int result, Intent data) {
    if (result != Activity.RESULT_OK || data == null) return;
    if (request == PICK) {
      ArrayList<Uri> uris = new ArrayList<>();
      ClipData clips = data.getClipData();
      if (clips != null) {
        for (int i = 0; i < clips.getItemCount(); i++) {
          Uri u = clips.getItemAt(i).getUri();
          if (u != null) uris.add(u);
        }
      } else if (data.getData() != null) uris.add(data.getData());
      String kind = pendingKind, peer = pendingPeer;
      if (uris.isEmpty() || peer.isEmpty()) return;
      a.toast("Подготовка вложений…");
      MainActivity.io.execute(
          () -> {
            for (Uri u : uris) importFile(peer, kind, u);
          });
    } else if (request == SAVE && data.getData() != null) {
      String path = exportPath;
      Uri u = data.getData();
      MainActivity.io.execute(
          () -> {
            try (InputStream in = new FileInputStream(path);
                OutputStream out = resolver.openOutputStream(u, "w")) {
              transfer(in, out);
              notice("Файл сохранён");
            } catch (Exception e) {
              notice("Не удалось сохранить файл");
            }
          });
    }
  }

  private void notice(String s) {
    a.ui.post(
        () -> {
          if (!a.isDestroyed()) a.toast(s);
        });
  }

  private void transfer(InputStream in, OutputStream out) throws IOException {
    if (in == null || out == null) throw new IOException("Файл недоступен");
    long count = 0;
    byte[] buf = new byte[65536];
    int n;
    while ((n = in.read(buf)) != -1) {
      count += n;
      if (count > LIMIT) throw new IOException("Файл больше 512 МиБ");
      out.write(buf, 0, n);
    }
  }

  private File temp() {
    return new File(
        new File(Core.root(a), "import"), UUID.randomUUID().toString().replace("-", ""));
  }

  private void importFile(String peer, String kind, Uri u) {
    File f = temp();
    try {
      if (!"content".equals(u.getScheme()))
        throw new IOException("Выберите файл через системное меню");
      String name = null;
      String type = safeType(resolver.getType(u));
      try (Cursor c =
          resolver.query(
              u,
              new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
              null,
              null,
              null)) {
        if (c != null && c.moveToFirst()) {
          int n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME),
              s = c.getColumnIndex(OpenableColumns.SIZE);
          if (n >= 0) name = c.getString(n);
          if (s >= 0 && c.getLong(s) > LIMIT) throw new IOException("Файл больше 512 МиБ");
        }
      }
      try (InputStream in = resolver.openInputStream(u);
          FileOutputStream out = new FileOutputStream(f)) {
        transfer(in, out);
        out.getFD().sync();
      }
      JSONObject r =
          call(
              "send",
              "peer",
              peer,
              "stage",
              f.getName(),
              "message",
              json("kind", kind, "file", safeName(name), "mime", type));
      if (r.has("error")) notice(r.optString("error"));
    } catch (Exception e) {
      notice(e.getMessage() == null ? "Ошибка чтения файла" : e.getMessage());
    } finally {
      if (f.exists()) f.delete();
    }
  }

  private static Bitmap bitmap(String path, int max) {
    BitmapFactory.Options opts = new BitmapFactory.Options();
    opts.inJustDecodeBounds = true;
    BitmapFactory.decodeFile(path, opts);
    if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
    opts.inJustDecodeBounds = false;
    opts.inSampleSize = 1;
    while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > max)
      opts.inSampleSize *= 2;
    Bitmap image = BitmapFactory.decodeFile(path, opts);
    if (image == null) return null;
    try {
      int turn = new ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
      Matrix matrix = new Matrix();
      if (turn == 6) matrix.setRotate(90);
      else if (turn == 8) matrix.setRotate(-90);
      else if (turn == 3) matrix.setRotate(180);
      else return image;
      return Bitmap.createBitmap(image, 0, 0, image.getWidth(), image.getHeight(), matrix, true);
    } catch (Exception ignored) {
      return image;
    }
  }

  private static Bitmap frame(String path) {
    MediaMetadataRetriever r = new MediaMetadataRetriever();
    try {
      r.setDataSource(path);
      if (Build.VERSION.SDK_INT >= 27)
        return r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 540, 540);
      return r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
    } catch (RuntimeException ignored) {
      return null;
    } finally {
      try {
        r.release();
      } catch (Exception ignored) {
      }
    }
  }

  void preview(JSONObject m, ImageView view) {
    String path = m.optString("path");
    Bitmap cached = images.get(path);
    if (cached != null) {
      view.setImageBitmap(cached);
      return;
    }
    view.setTag(path);
    previews.execute(
        () -> {
          Bitmap found = images.get(path);
          if (found == null)
            found = m.optString("kind").equals("video") ? frame(path) : bitmap(path, 700);
          if (found == null) return;
          Bitmap image = found;
          images.put(path, image);
          a.ui.post(
              () -> {
                if (!a.isDestroyed() && path.equals(view.getTag())) view.setImageBitmap(image);
              });
        });
  }

  void view(JSONObject m) {
    Dialog dlg = new Dialog(a, android.R.style.Theme_Material_NoActionBar);
    FrameLayout body = new FrameLayout(a);
    body.setBackgroundColor(Color.BLACK);
    if (m.optString("kind").equals("video")) {
      VideoView movie = new VideoView(a);
      body.addView(movie, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER));
      movie.setVideoPath(m.optString("path"));
      MediaController controls = new MediaController(a);
      controls.setAnchorView(movie);
      movie.setMediaController(controls);
      movie.setOnErrorListener(
          (mp, what, extra) -> {
            dlg.dismiss();
            open(m, false);
            return true;
          });
      movie.setOnPreparedListener(mp -> movie.start());
      dlg.setOnDismissListener(d -> movie.stopPlayback());
    } else {
      ImageView img = new ImageView(a);
      img.setScaleType(ImageView.ScaleType.FIT_CENTER);
      body.addView(img, MATCH_PARENT, MATCH_PARENT);
      previews.execute(
          () -> {
            Bitmap image = bitmap(m.optString("path"), 2200);
            a.ui.post(
                () -> {
                  if (!dlg.isShowing()) return;
                  if (image == null) {
                    dlg.dismiss();
                    open(m, false);
                  } else img.setImageBitmap(image);
                });
          });
    }
    LinearLayout tools = art.row();
    tools.setPadding(art.d(10), art.d(12), art.d(10), art.d(10));
    tools.addView(art.icon("close", "Закрыть", WHITE, 0x99000000, dlg::dismiss));
    tools.addView(new Space(a), art.stretch());
    tools.addView(art.button("Сохранить", false, () -> save(m)));
    body.addView(tools, MATCH_PARENT, WRAP_CONTENT);
    dlg.setContentView(body);
    dlg.show();
  }

  private boolean granted(String key) {
    return a.checkSelfPermission(key) == PackageManager.PERMISSION_GRANTED;
  }

  void record(String peer) {
    voicePeer = peer;
    persist();
    if (!granted(Manifest.permission.RECORD_AUDIO)) {
      a.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, AUDIO);
      return;
    }
    if (!a.isCurrent(peer) || recorder != null) return;
    stopPlayback();
    File dest = temp();
    MediaRecorder r = new MediaRecorder();
    try {
      r.setAudioSource(MediaRecorder.AudioSource.MIC);
      r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
      r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
      r.setAudioSamplingRate(24000);
      r.setAudioEncodingBitRate(48000);
      r.setAudioChannels(1);
      r.setOutputFile(dest.getAbsolutePath());
      r.prepare();
      r.start();
      recorder = r;
      recording = dest;
      a.recording(true);
    } catch (Exception e) {
      r.release();
      dest.delete();
      a.toast("Микрофон недоступен");
    }
  }

  boolean isRecording() {
    return recorder != null;
  }

  private boolean stopRecord() {
    if (recorder == null) return false;
    boolean success = true;
    try {
      recorder.stop();
    } catch (RuntimeException e) {
      success = false;
    } finally {
      recorder.release();
      recorder = null;
      a.recording(false);
    }
    return success;
  }

  void cancelRecording() {
    if (recorder != null) {
      stopRecord();
      recording.delete();
    }
  }

  void finishRecording() {
    if (recorder == null) return;
    File f = recording;
    if (!stopRecord() || f.length() < 64) {
      f.delete();
      a.toast("Запись слишком короткая");
      return;
    }
    a.send(
        voicePeer,
        json("kind", "voice", "mime", "audio/mp4", "file", "Голосовое.m4a"),
        f.getName(),
        ok -> {
          if (!ok) f.delete();
        });
  }

  boolean playing(JSONObject m) {
    return m.optString("path").equals(playing);
  }

  TextView position(JSONObject m, int color) {
    TextView label = art.line("", 13, color, false);
    label.post(
        new Runnable() {
          public void run() {
            if (!label.isAttachedToWindow() || !playing(m) || player == null) return;
            try {
              int seconds = player.getCurrentPosition() / 1000, total = player.getDuration() / 1000;
              label.setText(
                  String.format(
                      Locale.ROOT,
                      "%d:%02d  /  %d:%02d",
                      seconds / 60,
                      seconds % 60,
                      total / 60,
                      total % 60));
              label.postDelayed(this, 500);
            } catch (IllegalStateException ignored) {
            }
          }
        });
    return label;
  }

  void play(JSONObject m) {
    String path = m.optString("path");
    boolean same = path.equals(playing);
    stopPlayback();
    if (same) {
      a.refresh();
      return;
    }
    try {
      player = new MediaPlayer();
      playing = path;
      player.setDataSource(path);
      player.setOnPreparedListener(
          mp -> {
            if (mp == player) {
              mp.start();
              a.refresh();
            }
          });
      player.setOnCompletionListener(
          mp -> {
            if (mp == player) {
              stopPlayback();
              a.refresh();
            }
          });
      player.setOnErrorListener(
          (mp, w, e) -> {
            if (mp == player) {
              stopPlayback();
              a.refresh();
              a.toast("Ошибка воспроизведения");
            }
            return true;
          });
      player.prepareAsync();
    } catch (Exception e) {
      stopPlayback();
      a.toast("Голосовое сообщение недоступно");
    }
  }

  void stopPlayback() {
    if (player != null) {
      player.release();
      player = null;
      playing = null;
    }
  }

  void permission(int code) {
    if (code == AUDIO) {
      if (granted(Manifest.permission.RECORD_AUDIO)) record(voicePeer);
      else a.toast("Нужен доступ к микрофону");
    }
    if (code == PLACE) {
      if (granted(Manifest.permission.ACCESS_COARSE_LOCATION)) locate();
      else coordinates(null);
    }
  }

  void location(String peer) {
    placePeer = peer;
    persist();
    new AlertDialog.Builder(a)
        .setTitle("Геопозиция")
        .setItems(
            new String[] {"Определить на устройстве", "Указать координаты"},
            (d, i) -> {
              if (i == 1) {
                coordinates(null);
                return;
              }
              if (granted(Manifest.permission.ACCESS_COARSE_LOCATION)) locate();
              else
                a.requestPermissions(
                    new String[] {
                      Manifest.permission.ACCESS_COARSE_LOCATION,
                      Manifest.permission.ACCESS_FINE_LOCATION
                    },
                    PLACE);
            })
        .show();
  }

  private void locate() {
    stopLocation();
    Location best = null;
    if (locations == null) {
      coordinates(null);
      return;
    }
    listener =
        new LocationListener() {
          public void onLocationChanged(Location location) {
            if (listener != this) return;
            stopLocation();
            coordinates(location);
          }

          public void onProviderDisabled(String provider) {}

          public void onProviderEnabled(String provider) {}

          public void onStatusChanged(String provider, int status, Bundle extras) {}
        };
    boolean started = false;
    for (String provider :
        new String[] {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
      try {
        if (!locations.isProviderEnabled(provider)) continue;
        Location recent = locations.getLastKnownLocation(provider);
        if (recent != null && (best == null || recent.getTime() > best.getTime())) best = recent;
        locations.requestSingleUpdate(provider, listener, Looper.getMainLooper());
        started = true;
      } catch (RuntimeException ignored) {
      }
    }
    if (best != null && Math.abs(System.currentTimeMillis() - best.getTime()) < 120000) {
      stopLocation();
      coordinates(best);
      return;
    }
    if (!started) {
      stopLocation();
      coordinates(null);
      return;
    }
    a.toast("Определяем координаты…");
    a.ui.postDelayed(timeout, 15000);
  }

  private void locationTimeout() {
    stopLocation();
    a.toast("Введите координаты вручную");
    coordinates(null);
  }

  private void stopLocation() {
    a.ui.removeCallbacks(timeout);
    if (listener != null) {
      try {
        locations.removeUpdates(listener);
      } catch (RuntimeException ignored) {
      }
      listener = null;
    }
  }

  private void coordinates(Location point) {
    String target = placePeer;
    if (!a.isCurrent(target)) return;
    LinearLayout b = art.box(LinearLayout.VERTICAL, 20);
    EditText lat = art.input("Широта"), lon = art.input("Долгота");
    for (EditText v : new EditText[] {lat, lon})
      v.setInputType(
          InputType.TYPE_CLASS_NUMBER
              | InputType.TYPE_NUMBER_FLAG_DECIMAL
              | InputType.TYPE_NUMBER_FLAG_SIGNED);
    if (point != null) {
      lat.setText(String.format(Locale.US, "%.6f", point.getLatitude()));
      lon.setText(String.format(Locale.US, "%.6f", point.getLongitude()));
    }
    b.addView(lat);
    art.gap(b, 10);
    b.addView(lon);
    AlertDialog dlg =
        new AlertDialog.Builder(a)
            .setTitle("Отправить геопозицию")
            .setView(b)
            .setPositiveButton("Отправить", null)
            .setNegativeButton("Отмена", null)
            .create();
    dlg.show();
    dlg.getButton(DialogInterface.BUTTON_POSITIVE)
        .setOnClickListener(
            v -> {
              try {
                double x = Double.parseDouble(lat.getText().toString().replace(',', '.')),
                    y = Double.parseDouble(lon.getText().toString().replace(',', '.'));
                if (!(Math.abs(x) <= 90 && Math.abs(y) <= 180)) throw new NumberFormatException();
                a.send(target, json("kind", "location", "lat", x, "lon", y));
                dlg.dismiss();
              } catch (NumberFormatException e) {
                lat.setError("Проверьте широту и долготу");
              }
            });
  }

  void background() {
    cancelRecording();
    stopPlayback();
    stopLocation();
  }

  void close() {
    background();
    previews.shutdownNow();
    images.evictAll();
  }
}
