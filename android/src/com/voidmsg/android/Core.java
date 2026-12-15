package com.voidmsg.android;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class Core {
  static {
    System.loadLibrary("voidcore");
  }

  private static native byte[] start(byte[] root);

  private static native byte[] invoke(byte[] input);

  static native byte[] event();

  static File root(Context c) {
    return new File(c.getFilesDir(), "peer");
  }

  static synchronized void ensure(Context c) {
    if (ready) return;
    JSONObject v = decode(start(bytes(root(c).getAbsolutePath())));
    if (v.has("error")) throw new IllegalStateException(v.optString("error"));
    ready = true;
  }

  private static boolean ready;

  private static byte[] bytes(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }

  static JSONObject decode(byte[] v) {
    try {
      return new JSONObject(new String(v, StandardCharsets.UTF_8));
    } catch (Exception e) {
      return json("error", "Не удалось прочитать ответ сервиса");
    }
  }

  static JSONObject json(Object... fields) {
    JSONObject o = new JSONObject();
    try {
      for (int i = 0; i < fields.length; i += 2) o.put((String) fields[i], fields[i + 1]);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return o;
  }

  static JSONObject call(String op, Object... fields) {
    JSONObject o = json(fields);
    try {
      o.put("op", op);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return decode(invoke(bytes(o.toString())));
  }

  static JSONArray array(JSONObject o, String k) {
    JSONArray a = o.optJSONArray(k);
    return a == null ? new JSONArray() : a;
  }
}
