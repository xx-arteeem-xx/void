package com.voidmsg.android;

import static android.view.ViewGroup.LayoutParams.*;
import static com.voidmsg.android.Art.*;
import static com.voidmsg.android.Core.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;
import org.json.*;

final class Chat {
  final MainActivity a;
  final Art art;
  final String id;
  final LinearLayout page, composer, quoteBar, recorder;
  final EditText input;
  final TextView subtitle, quote, recClock;
  final Art.Symbol send;
  final ListView list;
  final ArrayList<JSONObject> messages = new ArrayList<>();
  final Rows adapter = new Rows();
  final SharedPreferences prefs;
  boolean goBottom = true, more, loading, sending;
  private String reply = "";
  private long recordingStart;
  private final Runnable tick =
      new Runnable() {
        public void run() {
          if (!a.media.isRecording()) return;
          long sec = (SystemClock.elapsedRealtime() - recordingStart) / 1000;
          recClock.setText(String.format(Locale.ROOT, "Запись  %02d:%02d", sec / 60, sec % 60));
          a.ui.postDelayed(this, 500);
        }
      };

  Chat(MainActivity activity, String peer) {
    a = activity;
    art = a.art;
    id = peer;
    prefs = a.getSharedPreferences("draft", 0);
    page = art.col();
    page.setBackgroundColor(PAPER);
    JSONObject contact = a.peers.get(id);
    LinearLayout top = art.row();
    top.setPadding(art.d(2), art.d(9), art.d(6), art.d(9));
    top.setBackgroundColor(SURFACE);
    top.addView(art.icon("back", "Назад", INK, 0, a::back));
    top.addView(art.avatar(contact.optString("name"), false, 40));
    art.gap(top, 10);
    LinearLayout title = art.col();
    title.addView(art.line(contact.optString("name"), 18, INK, true));
    art.gap(title, 3);
    subtitle = art.line("", 13, DIM, false);
    title.addView(subtitle);
    title.setOnClickListener(v -> details());
    top.addView(title, art.stretch());
    top.addView(art.icon("more", "О чате", INK, 0, this::details));
    page.addView(top);
    list = new ListView(a);
    list.setStackFromBottom(true);
    list.setDivider(null);
    list.setCacheColorHint(0);
    list.setSelector(android.R.color.transparent);
    list.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
    list.setPadding(art.d(12), art.d(14), art.d(12), art.d(12));
    list.setClipToPadding(false);
    list.setAdapter(adapter);
    list.setOnScrollListener(
        new AbsListView.OnScrollListener() {
          public void onScrollStateChanged(AbsListView v, int s) {}

          public void onScroll(AbsListView v, int first, int count, int total) {
            if (first == 0 && more && !loading && count > 0) {
              loading = true;
              list.post(() -> older());
            }
          }
        });
    page.addView(list, art.fill());
    quoteBar = art.row();
    quoteBar.setPadding(art.d(16), 0, art.d(6), 0);
    quoteBar.setBackgroundColor(SOFT);
    quoteBar.setVisibility(View.GONE);
    quote = art.line("", 14, PRIMARY, false);
    quoteBar.addView(quote, art.stretch());
    quoteBar.addView(art.icon("close", "Убрать цитату", PRIMARY, 0, () -> setQuote("")));
    page.addView(quoteBar);
    composer = art.row();
    composer.setPadding(art.d(4), art.d(8), art.d(8), art.d(10));
    composer.setBackgroundColor(SURFACE);
    composer.addView(art.icon("attach", "Вложение", DIM, 0, this::attachments));
    LinearLayout field = art.row();
    field.setBackground(art.shape(0xFF23262A, 14));
    field.setPadding(art.d(14), 0, 0, 0);
    input = new EditText(a);
    input.setHint("Сообщение");
    input.setTextSize(16);
    input.setTypeface(art.body);
    input.setHintTextColor(DIM);
    input.setTextColor(INK);
    input.setBackground(null);
    input.setPadding(0, art.d(10), 0, art.d(10));
    input.setMaxLines(5);
    input.setMinHeight(art.d(46));
    input.setGravity(Gravity.CENTER_VERTICAL);
    input.setInputType(
        InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(8000)});
    field.addView(input, art.stretch());
    field.addView(art.icon("smile", "Эмодзи и стикеры", DIM, 0, this::emoji));
    composer.addView(field, art.stretch());
    art.gap(composer, 7);
    send = (Art.Symbol) art.icon("mic", "Голосовое сообщение", PAPER, PRIMARY, this::sendOrRecord);
    composer.addView(send);
    page.addView(composer);
    input.addTextChangedListener(
        MainActivity.watch(
            () -> {
              boolean empty = input.getText().toString().trim().isEmpty();
              send.change(empty ? "mic" : "send", empty ? "Голосовое сообщение" : "Отправить");
            }));
    input.setText(prefs.getString(id, ""));
    input.setSelection(input.length());
    input.setOnKeyListener(
        (v, k, e) -> {
          if (k == KeyEvent.KEYCODE_ENTER
              && e.isCtrlPressed()
              && e.getAction() == KeyEvent.ACTION_DOWN) {
            sendOrRecord();
            return true;
          }
          return false;
        });
    recorder = art.row();
    recorder.setBackgroundColor(SURFACE);
    int pad = art.d(9);
    recorder.setPadding(pad, pad, pad, pad);
    recorder.addView(art.icon("close", "Отменить запись", RED, 0, a.media::cancelRecording));
    recClock = art.text("Запись  00:00", 17, RED, true);
    recorder.addView(recClock, art.stretch());
    recorder.addView(
        art.icon("send", "Отправить запись", PAPER, PRIMARY, a.media::finishRecording));
    recorder.setVisibility(View.GONE);
    page.addView(recorder);
  }

  void recording(boolean active) {
    recorder.setVisibility(active ? View.VISIBLE : View.GONE);
    composer.setVisibility(active ? View.GONE : View.VISIBLE);
    a.ui.removeCallbacks(tick);
    if (active) {
      a.hideKeyboard();
      recordingStart = SystemClock.elapsedRealtime();
      tick.run();
    }
  }

  private void sendOrRecord() {
    if (sending) return;
    String s = input.getText().toString();
    if (s.trim().isEmpty()) {
      a.media.record(id);
      return;
    }
    sending = true;
    JSONObject m = json("kind", "text", "text", s.trim(), "reply", reply);
    a.send(
        id,
        m,
        "",
        ok -> {
          sending = false;
          if (ok) {
            if (input.getText().toString().equals(s)) input.setText("");
            setQuote("");
            saveDraft();
          }
        });
  }

  void saveDraft() {
    prefs.edit().putString(id, input.getText().toString()).apply();
  }

  void refresh() {
    JSONObject p = a.peers.get(id);
    if (p == null) return;
    String route = p.optString("route"), s;
    switch (route) {
      case "lan":
        s = "В сети · по Wi-Fi";
        break;
      case "direct":
        s = "В сети · напрямую";
        break;
      case "relay":
        s = "В сети · через TURN";
        break;
      default:
        s =
            p.optBoolean("waiting")
                ? "Ожидание доставки"
                : p.optBoolean("online") ? "В сети" : "Сейчас не в сети";
    }
    subtitle.setText(s);
    subtitle.setTextColor(!route.isEmpty() ? GREEN : DIM);
    if (p.optInt("unread") > 0 && a.isCurrent(id)) call("read", "peer", id);
    boolean end = goBottom || list.getLastVisiblePosition() >= messages.size() - 2;
    long before = 0;
    int remaining = Math.max(60, messages.size());
    ArrayList<JSONObject> updated = new ArrayList<>();
    do {
      JSONArray batch = array(call("messages", "peer", id, "before", before), "items");
      more = batch.length() == 60;
      for (int i = 0; i < batch.length(); i++) {
        JSONObject r = batch.optJSONObject(i);
        updated.add(r);
        before = r.optLong("seq");
      }
      remaining -= batch.length();
    } while (more && remaining > 0);
    Collections.reverse(updated);
    messages.clear();
    messages.addAll(updated);
    adapter.notifyDataSetChanged();
    if (end) list.setSelection(Math.max(0, adapter.getCount() - 1));
    goBottom = false;
  }

  private void older() {
    if (!more || messages.isEmpty()) {
      loading = false;
      return;
    }
    int first = list.getFirstVisiblePosition(),
        offset = list.getChildAt(0) == null ? 0 : list.getChildAt(0).getTop();
    JSONArray batch =
        array(call("messages", "peer", id, "before", messages.get(0).optLong("seq")), "items");
    more = batch.length() == 60;
    for (int i = 0; i < batch.length(); i++) messages.add(0, batch.optJSONObject(i));
    adapter.notifyDataSetChanged();
    list.setSelectionFromTop(first + batch.length(), offset - list.getPaddingTop());
    loading = false;
  }

  private String localAddress() {
    int port = a.state.optInt("port");
    android.net.ConnectivityManager cm = a.getSystemService(android.net.ConnectivityManager.class);
    for (android.net.Network network : cm.getAllNetworks()) {
      android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(network);
      if (caps == null || !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI))
        continue;
      android.net.LinkProperties links = cm.getLinkProperties(network);
      if (links == null) continue;
      for (android.net.LinkAddress link : links.getLinkAddresses()) {
        java.net.InetAddress ip = link.getAddress();
        if (ip instanceof java.net.Inet4Address && !ip.isLoopbackAddress()) {
          return "Этот телефон в Wi-Fi   " + ip.getHostAddress() + ":" + port;
        }
      }
    }
    return "Локальный порт этого телефона  " + port;
  }

  private void details() {
    LinearLayout b = art.box(LinearLayout.VERTICAL, 20);
    b.addView(art.text("Открытый ключ собеседника", 14, DIM, true));
    art.gap(b, 7);
    TextView key = art.mono(id, 13, PRIMARY);
    key.setTextIsSelectable(true);
    b.addView(key);
    art.gap(b, 16);
    TextView local = art.text(localAddress(), 15, INK, true);
    local.setTextIsSelectable(true);
    b.addView(local);
    art.gap(b, 8);
    b.addView(
        art.text(
            "Если сеть блокирует автообнаружение, введите IP и порт собеседника.", 14, DIM, false));
    art.gap(b, 10);
    EditText address = art.input("192.168.1.23:45678");
    b.addView(address);
    new AlertDialog.Builder(a)
        .setTitle(a.peers.get(id).optString("name"))
        .setView(b)
        .setPositiveButton(
            "Соединиться",
            (dlg, w) -> {
              String addr = address.getText().toString().trim();
              if (!addr.isEmpty()) {
                if (!addr.matches("(?:[0-9.]+|\\[[0-9a-fA-F:%]+\\]):[0-9]{1,5}")) {
                  a.toast("Укажите IP и порт");
                  return;
                }
                call("lan", "peer", id, "address", addr);
              }
              call("open", "peer", id);
            })
        .setNegativeButton("Закрыть", null)
        .show();
  }

  private void attachments() {
    LinearLayout b = art.box(LinearLayout.VERTICAL, 16);
    AlertDialog dlg = new AlertDialog.Builder(a).setView(b).create();
    String[] symbols = {"photo", "video", "file", "location", "poll", "smile"};
    String[] labels = {"Фото", "Видео", "Файл", "Место", "Опрос", "Стикеры"};
    Runnable[] actions = {
      () -> a.media.pick(id, "photo"),
      () -> a.media.pick(id, "video"),
      () -> a.media.pick(id, "file"),
      () -> a.media.location(id),
      this::poll,
      this::emoji
    };
    for (int i = 0; i < 2; i++) {
      LinearLayout row = art.row();
      for (int j = 0; j < 3; j++) {
        int k = i * 3 + j;
        LinearLayout cell = art.box(LinearLayout.VERTICAL, 10);
        cell.setGravity(Gravity.CENTER);
        Runnable action =
            () -> {
              dlg.dismiss();
              actions[k].run();
            };
        cell.addView(art.icon(symbols[k], labels[k], PRIMARY, SOFT, action));
        art.gap(cell, 6);
        TextView caption = art.line(labels[k], 14, INK, false);
        caption.setGravity(Gravity.CENTER);
        cell.addView(caption);
        cell.setOnClickListener(v -> action.run());
        row.addView(cell, art.stretch());
      }
      b.addView(row);
    }
    bottom(dlg);
  }

  private void bottom(AlertDialog dlg) {
    dlg.show();
    Window w = dlg.getWindow();
    if (w != null) {
      w.setGravity(Gravity.BOTTOM);
      w.setBackgroundDrawable(art.shape(SURFACE, 22));
      w.setLayout(MATCH_PARENT, WRAP_CONTENT);
    }
  }

  private void emoji() {
    LinearLayout b = art.box(LinearLayout.VERTICAL, 14);
    AlertDialog dlg = new AlertDialog.Builder(a).setView(b).create();
    b.addView(art.text("Эмодзи", 16, INK, true));
    art.gap(b, 8);
    String[] emojis = {
      "😀", "😂", "🥰", "😍", "😎", "😅", "😢", "😮", "❤️", "👍", "👎", "🔥", "🙏", "🎉", "✨", "👋",
      "🤝", "💜", "😘", "🥳", "😴", "🤔", "💯", "👌"
    };
    for (int i = 0; i < 3; i++) {
      LinearLayout row = art.row();
      for (int j = 0; j < 8; j++) {
        String value = emojis[i * 8 + j];
        TextView t = art.text(value, 24, INK, false);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(art.d(42));
        t.setOnClickListener(
            v -> {
              int pos = Math.max(0, input.getSelectionStart());
              input.getText().insert(pos, value);
              dlg.dismiss();
              input.requestFocus();
            });
        row.addView(t, art.stretch());
      }
      b.addView(row);
    }
    art.gap(b, 12);
    b.addView(art.text("Стикеры", 16, INK, true));
    art.gap(b, 4);
    for (int i = 0; i < 2; i++) {
      LinearLayout row = art.row();
      for (int j = 0; j < 4; j++) {
        int n = i * 4 + j;
        Sticker st = new Sticker(a, n);
        st.setOnClickListener(
            v -> {
              dlg.dismiss();
              a.send(id, json("kind", "sticker", "text", String.valueOf(n)));
            });
        row.addView(st, new LinearLayout.LayoutParams(0, art.d(76), 1));
      }
      b.addView(row);
    }
    ScrollView scroll = new ScrollView(a);
    scroll.addView(b);
    dlg.setView(scroll);
    bottom(dlg);
  }

  private void poll() {
    LinearLayout b = art.box(LinearLayout.VERTICAL, 20);
    EditText q = art.input("Ваш вопрос");
    b.addView(q);
    art.gap(b, 14);
    b.addView(art.text("От 2 до 8 вариантов, каждый с новой строки", 14, DIM, false));
    art.gap(b, 8);
    EditText choices = art.input("Первый вариант\nВторой вариант");
    choices.setSingleLine(false);
    choices.setMinLines(3);
    choices.setMaxLines(8);
    choices.setGravity(Gravity.TOP);
    b.addView(choices);
    AlertDialog dlg =
        new AlertDialog.Builder(a)
            .setTitle("Опрос")
            .setView(b)
            .setPositiveButton("Отправить", null)
            .setNegativeButton("Отмена", null)
            .create();
    dlg.show();
    dlg.getButton(DialogInterface.BUTTON_POSITIVE)
        .setOnClickListener(
            v -> {
              ArrayList<String> opts = new ArrayList<>();
              for (String item : choices.getText().toString().split("\n"))
                if (!item.trim().isEmpty()) opts.add(item.trim());
              if (q.getText().toString().trim().isEmpty()) {
                q.setError("Введите вопрос");
                return;
              }
              if (opts.size() < 2 || opts.size() > 8 || new HashSet<>(opts).size() != opts.size()) {
                choices.setError("Добавьте от 2 до 8 разных вариантов");
                return;
              }
              a.send(
                  id,
                  json(
                      "kind",
                      "poll",
                      "text",
                      q.getText().toString().trim(),
                      "options",
                      new JSONArray(opts)),
                  "",
                  ok -> {
                    if (ok) dlg.dismiss();
                  });
            });
  }

  private void setQuote(String s) {
    reply = s;
    quote.setText(s);
    quoteBar.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
  }

  private String plain(JSONObject r) {
    switch (r.optString("kind")) {
      case "location":
        return coords(r);
      case "sticker":
        return "Стикер";
      case "voice":
        return "Голосовое сообщение";
      default:
        return r.optString("text", r.optString("file"));
    }
  }

  private String coords(JSONObject r) {
    return String.format(Locale.US, "%.6f, %.6f", r.optDouble("lat", 0), r.optDouble("lon", 0));
  }

  private void actions(JSONObject r) {
    String value = plain(r);
    ArrayList<String> names =
        new ArrayList<>(Arrays.asList("Ответить", "Копировать", "Поделиться"));
    if (r.has("path")) names.add("Сохранить в…");
    new AlertDialog.Builder(a)
        .setItems(
            names.toArray(new String[0]),
            (dialog, n) -> {
              switch (n) {
                case 0:
                  int len = Math.min(110, value.codePointCount(0, value.length()));
                  setQuote(value.substring(0, value.offsetByCodePoints(0, len)));
                  a.focus(input);
                  break;
                case 1:
                  a.copy(value);
                  break;
                case 2:
                  if (r.has("path")) a.media.open(r, true);
                  else a.share(value);
                  break;
                case 3:
                  a.media.save(r);
                  break;
              }
            })
        .show();
  }

  private View message(JSONObject r, boolean date) {
    boolean out = r.optBoolean("out"), sticker = "sticker".equals(r.optString("kind"));
    int fg = INK, sub = out && !sticker ? 0xFFEACD85 : DIM;
    LinearLayout row = art.col();
    row.setPadding(0, art.d(3), 0, art.d(3));
    row.setGravity(out ? Gravity.END : Gravity.START);
    if (date) {
      TextView day =
          art.text(
              android.text.format.DateUtils.isToday(r.optLong("at"))
                  ? "Сегодня"
                  : a.date(r.optLong("at")),
              13,
              DIM,
              true);
      day.setPadding(0, art.d(10), 0, art.d(10));
      day.setGravity(Gravity.CENTER);
      row.addView(day, MATCH_PARENT, WRAP_CONTENT);
    }
    LinearLayout bubble = art.col();
    bubble.setPadding(art.d(13), art.d(10), art.d(13), art.d(7));
    if (!sticker) bubble.setBackground(art.bubble(out));
    int max =
        Math.max(
            art.d(150), (int) (a.getResources().getDisplayMetrics().widthPixels * .74) - art.d(20));
    if (!r.optString("reply").isEmpty()) {
      TextView ref = art.text("│  " + r.optString("reply"), 14, sub, false);
      ref.setMaxWidth(max);
      ref.setMaxLines(2);
      ref.setEllipsize(TextUtils.TruncateAt.END);
      bubble.addView(ref, WRAP_CONTENT, WRAP_CONTENT);
      art.gap(bubble, 6);
    }
    String kind = r.optString("kind");
    if (sticker) {
      bubble.addView(new Sticker(a, r.optInt("text")), art.d(130), art.d(130));
    } else if (kind.equals("text")) {
      TextView body = art.text(r.optString("text"), 17, fg, false);
      body.setMaxWidth(max);
      body.setTextIsSelectable(false);
      bubble.addView(body, WRAP_CONTENT, WRAP_CONTENT);
    } else if (kind.equals("poll")) {
      drawPoll(bubble, r, max, fg, sub);
    } else if (kind.equals("location")) {
      LinearLayout loc = art.row();
      loc.addView(art.icon("location", "Открыть на карте", fg, 0, () -> map(r)));
      TextView position = art.text("Геопозиция\n" + coords(r), 15, fg, true);
      position.setMaxWidth(max - art.d(46));
      loc.addView(position);
      bubble.addView(loc, WRAP_CONTENT, WRAP_CONTENT);
      bubble.setOnClickListener(v -> map(r));
    } else if (r.has("path")) {
      if (kind.equals("photo") || kind.equals("video")) {
        FrameLayout preview = new FrameLayout(a);
        preview.setBackground(art.shape(0x22152944, 13));
        preview.setClipToOutline(true);
        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setContentDescription(kind.equals("photo") ? "Фото" : "Видео");
        preview.addView(img, MATCH_PARENT, MATCH_PARENT);
        a.media.preview(r, img);
        if (kind.equals("video"))
          preview.addView(
              art.icon("play", "Воспроизвести видео", WHITE, 0x99000000, () -> a.media.view(r)),
              new FrameLayout.LayoutParams(art.d(48), art.d(48), Gravity.CENTER));
        bubble.addView(preview, Math.min(max, art.d(240)), art.d(166));
        bubble.setOnClickListener(v -> a.media.view(r));
      } else {
        boolean voice = kind.equals("voice");
        LinearLayout file = art.row();
        Runnable play =
            () -> {
              if (voice) a.media.play(r);
              else a.media.open(r, false);
            };
        boolean playing = voice && a.media.playing(r);
        String symbol = voice ? (playing ? "stop" : "play") : "file";
        String action = voice ? (playing ? "Остановить" : "Воспроизвести") : "Открыть";
        file.addView(art.icon(symbol, action, fg, 0x28FFFFFF, play));
        art.gap(file, 8);
        LinearLayout title = art.col();
        TextView name = art.text(voice ? "Голосовое сообщение" : r.optString("file"), 15, fg, true);
        name.setMaxWidth(max - art.d(55));
        name.setMaxLines(3);
        name.setEllipsize(TextUtils.TruncateAt.END);
        title.addView(name, WRAP_CONTENT, WRAP_CONTENT);
        art.gap(title, 5);
        if (playing) title.addView(a.media.position(r, sub), WRAP_CONTENT, WRAP_CONTENT);
        else
          title.addView(
              art.text(
                  android.text.format.Formatter.formatShortFileSize(a, r.optLong("size")),
                  13,
                  sub,
                  false),
              WRAP_CONTENT,
              WRAP_CONTENT);
        file.addView(title, WRAP_CONTENT, WRAP_CONTENT);
        bubble.addView(file, WRAP_CONTENT, WRAP_CONTENT);
        bubble.setOnClickListener(v -> play.run());
      }
    }
    String info = a.clock(r.optLong("at"));
    if (out) info += r.optBoolean("sent") ? "  ✓✓" : "  ◷";
    TextView meta = art.mono(info, 12, sub);
    meta.setContentDescription(
        out ? (r.optBoolean("sent") ? "Доставлено " : "В очереди ") + info : info);
    meta.setGravity(Gravity.END);
    meta.setPadding(art.d(8), art.d(4), 0, 0);
    LinearLayout.LayoutParams end = art.lp(WRAP_CONTENT, WRAP_CONTENT);
    end.gravity = Gravity.END;
    bubble.addView(meta, end);
    bubble.setOnLongClickListener(
        v -> {
          actions(r);
          return true;
        });
    row.addView(bubble, WRAP_CONTENT, WRAP_CONTENT);
    return row;
  }

  private void map(JSONObject r) {
    String loc = coords(r).replace(" ", "");
    try {
      a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + loc + "?q=" + loc)));
    } catch (ActivityNotFoundException ex) {
      a.copy(loc);
    }
  }

  private void drawPoll(LinearLayout box, JSONObject m, int max, int fg, int sub) {
    box.addView(art.text("Опрос", 13, sub, true));
    art.gap(box, 6);
    TextView q = art.text(m.optString("text"), 17, fg, true);
    q.setMaxWidth(max);
    box.addView(q);
    JSONArray opts = array(m, "options");
    int mine = m.optInt("mine"), theirs = m.optInt("theirs");
    for (int i = 0; i < opts.length(); i++) {
      int n = i + 1, count = (mine == n ? 1 : 0) + (theirs == n ? 1 : 0);
      art.gap(box, 7);
      LinearLayout row = art.row();
      row.setPadding(art.d(10), art.d(10), art.d(10), art.d(10));
      row.setBackground(art.press(mine == n ? 0xFF305347 : SURFACE, 12));
      row.addView(
          art.text((mine == n ? "✓  " : "") + opts.optString(i), 15, INK, false), art.stretch());
      art.gap(row, 10);
      row.addView(art.text("" + count, 14, PRIMARY, true));
      row.setOnClickListener(
          v -> a.send(id, json("kind", "vote", "target", m.optString("id"), "choice", n)));
      box.addView(row, Math.min(art.d(252), max), WRAP_CONTENT);
    }
  }

  private final class Rows extends BaseAdapter {
    public int getCount() {
      return Math.max(1, messages.size());
    }

    public Object getItem(int position) {
      return messages.isEmpty() ? null : messages.get(position);
    }

    public long getItemId(int position) {
      return messages.isEmpty() ? 0 : messages.get(position).optLong("seq");
    }

    public View getView(int pos, View recycled, ViewGroup parent) {
      if (messages.isEmpty()) {
        TextView t = art.text("Начало переписки", 14, DIM, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 0, 0, art.d(22));
        return t;
      }
      JSONObject r = messages.get(pos);
      boolean day =
          pos == 0 || !a.date(r.optLong("at")).equals(a.date(messages.get(pos - 1).optLong("at")));
      return message(r, day);
    }
  }
}
