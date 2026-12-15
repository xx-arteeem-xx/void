package com.voidmsg.android;

import static android.view.ViewGroup.LayoutParams.*;
import static com.voidmsg.android.Art.*;
import static com.voidmsg.android.Core.*;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.*;

public final class MainActivity extends Activity implements LinkService.Listener {
  static final ExecutorService io = Executors.newFixedThreadPool(3);
  final Handler ui = new Handler(Looper.getMainLooper());
  Art art;
  FrameLayout root;
  JSONObject state, profile;
  final Map<String, JSONObject> peers = new LinkedHashMap<>();
  private String screen = "", searchRef = "", pairRef = "", pendingOpen = "";
  private EditText login, server, search;
  private LinearLayout results, pcList;
  private TextView status, searchNote;
  private Chat chat;
  Media media;
  private boolean foreground;
  private String selectedInvite = "";
  private SharedPreferences prefs;
  private final Runnable lookup = () -> find();
  private final Runnable update = () -> refresh();

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    art = new Art(this);
    prefs = getSharedPreferences("ui", 0);
    root = new FrameLayout(this);
    root.setBackgroundColor(PAPER);
    if (Build.VERSION.SDK_INT >= 35)
      root.setOnApplyWindowInsetsListener(
          (v, insets) -> {
            Insets in =
                insets.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
            v.setPadding(in.left, in.top, in.right, in.bottom);
            return WindowInsets.CONSUMED;
          });
    setContentView(root);
    try {
      Core.ensure(this);
    } catch (Throwable e) {
      errorPage(e);
      return;
    }
    media = new Media(this);
    startForegroundService(new Intent(this, LinkService.class));
    load();
    readIntent(getIntent());
    if (b != null && pendingOpen.isEmpty()) pendingOpen = b.getString("thread", "");
    if (profile.optBoolean("registered")) home();
    else register();
    openIntent();
  }

  private void errorPage(Throwable t) {
    TextView msg = art.text("Не удалось запустить VOID.\n" + t.getMessage(), 17, RED, true);
    msg.setPadding(48, 100, 48, 20);
    root.addView(msg);
  }

  @Override
  public void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    if (chat != null) b.putString("thread", chat.id);
    if (media != null) media.persist();
  }

  @Override
  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    readIntent(i);
    openIntent();
  }

  private void readIntent(Intent i) {
    if (i == null) return;
    if (Intent.ACTION_VIEW.equals(i.getAction())
        && i.getData() != null
        && ("void".equals(i.getScheme()) || "struna".equals(i.getScheme()))) selectedInvite = i.getDataString();
    if ("com.voidmsg.android.OPEN".equals(i.getAction()))
      pendingOpen = i.getStringExtra("peer") == null ? "" : i.getStringExtra("peer");
  }

  private void openIntent() {
    if (!pendingOpen.isEmpty() && peers.containsKey(pendingOpen)) {
      openChat(pendingOpen);
      pendingOpen = "";
    }
    if (!selectedInvite.isEmpty() && screen.equals("register")) server.setText(selectedInvite);
  }

  @Override
  protected void onStart() {
    super.onStart();
    if (media == null) return;
    foreground = true;
    LinkService.listeners.add(this);
    refresh();
    if (chat != null) visible(chat.id);
  }

  @Override
  protected void onStop() {
    foreground = false;
    LinkService.listeners.remove(this);
    LinkService.visiblePeer = "";
    if (chat != null) chat.saveDraft();
    if (media != null) media.background();
    super.onStop();
  }

  @Override
  protected void onDestroy() {
    ui.removeCallbacksAndMessages(null);
    if (media != null) media.close();
    super.onDestroy();
  }

  void visible(String peer) {
    if (!foreground) return;
    LinkService.visiblePeer = peer;
    getSystemService(NotificationManager.class).cancel(peer, 2);
  }

  private void load() {
    state = call("state");
    profile = state.optJSONObject("profile");
    if (profile == null) profile = new JSONObject();
    JSONArray a = array(state, "contacts");
    peers.clear();
    for (int i = 0; i < a.length(); i++) {
      JSONObject p = a.optJSONObject(i);
      if (p != null) peers.put(p.optString("id"), p);
    }
  }

  void refresh() {
    if (isDestroyed() || media == null) return;
    load();
    switch (screen) {
      case "register":
        if (profile.optBoolean("registered")) {
          home();
          requestNotices();
        } else {
          status.setText(profile.optString("invite").isEmpty() ? "" : state.optString("status"));
          showServers();
        }
        break;
      case "home":
        renderContacts();
        break;
      case "thread":
        if (chat != null) chat.refresh();
        break;
      case "settings":
        status.setText(state.optString("status"));
        break;
      case "search":
        if (!state.optBoolean("online")) {
          results.removeAllViews();
          searchNote.setText("Для поиска нового контакта подключитесь к каталогу.");
        }
        break;
    }
  }

  @Override
  public void changed(JSONObject ev) {
    String t = ev.optString("t"), ref = ev.optString("ref");
    if (t.equals("found") && screen.equals("search") && ref.equals(searchRef)) {
      JSONArray list = array(ev, "peers");
      results.removeAllViews();
      searchNote.setText(list.length() == 0 ? "Пользователь не найден" : "");
      for (int i = 0; i < list.length(); i++) {
        JSONObject p = list.optJSONObject(i);
        if (p != null) results.addView(contactRow(p, true));
      }
      return;
    }
    if (t.equals("paired") && !ref.isEmpty() && ref.equals(pairRef) && screen.equals("search")) {
      load();
      pairRef = "";
      openChat(ev.optString("peer"));
      return;
    }
    if (t.equals("error")) {
      toast(ev.optString("info"));
      pairRef = "";
      return;
    }
    if (t.equals("servers")) {
      if (screen.equals("register")) showServers();
      return;
    }
    if (chat != null && t.equals("incoming") && chat.id.equals(ev.optString("peer")) && foreground)
      call("read", "peer", chat.id);
    ui.removeCallbacks(update);
    ui.postDelayed(update, 28);
  }

  void show(String name, View content) {
    if (chat != null && !name.equals("thread")) {
      chat.saveDraft();
      chat = null;
      media.stopPlayback();
      LinkService.visiblePeer = "";
    }
    screen = name;
    ui.removeCallbacks(lookup);
    hideKeyboard();
    root.removeAllViews();
    root.addView(content, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
  }

  private void requestNotices() {
    if (Build.VERSION.SDK_INT >= 33
        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED)
      requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 91);
  }

  void toast(String msg) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
  }

  void hideKeyboard() {
    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
  }

  void focus(EditText e) {
    e.requestFocus();
    e.postDelayed(
        () -> {
          if (e.isAttachedToWindow())
            getSystemService(InputMethodManager.class)
                .showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
        },
        150);
  }

  void copy(String s) {
    getSystemService(android.content.ClipboardManager.class)
        .setPrimaryClip(ClipData.newPlainText("VOID", s));
    if (Build.VERSION.SDK_INT < 33) toast("Скопировано");
  }

  void share(String value) {
    startActivity(
        Intent.createChooser(
            new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, value),
            "Поделиться"));
  }

  void send(String peer, JSONObject message, String stage, Consumer<Boolean> completion) {
    io.execute(
        () -> {
          JSONObject v = call("send", "peer", peer, "message", message, "stage", stage);
          ui.post(
              () -> {
                if (isDestroyed()) return;
                boolean ok = !v.has("error");
                if (!ok) toast(v.optString("error"));
                if (completion != null) completion.accept(ok);
                if (ok && chat != null && chat.id.equals(peer)) {
                  chat.goBottom = true;
                  refresh();
                }
              });
        });
  }

  void send(String peer, JSONObject m) {
    send(peer, m, "", null);
  }

  private ScrollView scroll(View v) {
    ScrollView s = new ScrollView(this);
    s.setFillViewport(true);
    s.setVerticalScrollBarEnabled(false);
    s.addView(v, MATCH_PARENT, WRAP_CONTENT);
    return s;
  }

  private void label(LinearLayout box, String text) {
    art.gap(box, 18);
    box.addView(art.text(text, 14, INK, true));
    art.gap(box, 8);
  }

  private LinearLayout bar(String title) {
    LinearLayout l = art.row();
    l.setPadding(art.d(4), art.d(6), art.d(14), art.d(6));
    l.addView(art.icon("back", "Назад", INK, 0, this::back));
    l.addView(art.line(title, 21, INK, true), art.stretch());
    return l;
  }

  private void register() {
    LinearLayout body = art.col();
    int p = art.d(24);
    body.setPadding(p, art.d(26), p, p);
    body.addView(art.banner(), MATCH_PARENT, art.d(174));
    art.gap(body, 28);
    body.addView(art.text("Ваш профиль", 30, INK, true));
    art.gap(body, 9);
    body.addView(art.text(
        "Укажите имя и вставьте ссылку на каталог. Можно выбрать сервер в своей сети.", 16, DIM, false));
    art.gap(body, 6);
    label(body, "Имя пользователя");
    login = art.input("Например, Алиса");
    login.setText(profile.optString("name"));
    login.setImeOptions(EditorInfo.IME_ACTION_NEXT);
    body.addView(login);
    label(body, "Ссылка на каталог");
    pcList = art.col();
    body.addView(pcList);
    server = serverField();
    server.setText(selectedInvite.isEmpty() ? profile.optString("invite") : selectedInvite);
    body.addView(server);
    server.setOnEditorActionListener(
        (v, a, e) -> {
          if (a == EditorInfo.IME_ACTION_DONE) {
            connect();
            return true;
          }
          return false;
        });
    art.gap(body, 26);
    body.addView(art.button("Создать профиль", true, this::connect), MATCH_PARENT, WRAP_CONTENT);
    status = art.text("", 14, DIM, false);
    art.gap(body, 12);
    body.addView(status);
    show("register", scroll(body));
    showServers();
  }

  private EditText serverField() {
    EditText e = art.input("void://…");
    e.setInputType(
        InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_VARIATION_URI
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    e.setTypeface(art.mono);
    e.setTextSize(15);
    e.setImeOptions(EditorInfo.IME_ACTION_DONE);
    return e;
  }

  private void showServers() {
    pcList.removeAllViews();
    for (String addr : LinkService.servers.values()) {
      Uri u = Uri.parse(addr);
      String id = u.getLastPathSegment();
      if (id == null || id.length() < 10) continue;
      TextView b =
          art.button(
              "ПК  " + u.getHost() + "   ·   " + id.substring(0, 10),
              false,
              () -> {
                server.setText(addr);
                server.setSelection(0);
                hideKeyboard();
              });
      b.setTextSize(14);
      pcList.addView(b, MATCH_PARENT, WRAP_CONTENT);
      art.gap(pcList, 8);
    }
  }

  private void connect() {
    hideKeyboard();
    String name = login.getText().toString().trim();
    String address = server.getText().toString().trim();
    if (name.isEmpty()) {
      login.setError("Укажите имя");
      return;
    }
    if (address.isEmpty()) {
      server.setError("Вставьте ссылку на каталог");
      return;
    }
    JSONObject r = call("configure", "name", name, "invite", address);
    if (r.has("error")) {
      status.setText(r.optString("error"));
      status.setTextColor(RED);
      return;
    }
    status.setTextColor(PRIMARY);
    status.setText("Подключаемся…");
  }

  void home() {
    load();
    LinearLayout page = art.col();
    LinearLayout bar = art.row();
    bar.setPadding(art.d(20), art.d(14), art.d(8), art.d(8));
    bar.addView(art.text("Чаты", 30, INK, true), art.stretch());
    bar.addView(art.icon("search", "Поиск", INK, 0, this::search));
    bar.addView(art.icon("settings", "Настройки", INK, 0, this::settings));
    page.addView(bar);
    status = art.line("", 14, DIM, false);
    status.setTypeface(art.mono);
    status.setPadding(art.d(21), 0, art.d(12), art.d(13));
    status.setOnClickListener(v -> settings());
    page.addView(status);
    results = art.col();
    results.setPadding(art.d(8), 0, art.d(8), art.d(14));
    page.addView(scroll(results), art.fill());
    LinearLayout foot = art.row();
    foot.setPadding(art.d(18), art.d(8), art.d(18), art.d(16));
    foot.addView(art.button("Новый чат", true, this::search), art.stretch());
    page.addView(foot);
    show("home", page);
    renderContacts();
  }

  private void renderContacts() {
    String s =
        profile.optBoolean("local")
            ? "Только локальная сеть"
            : state.optBoolean("online") ? "На связи" : "Каталог недоступен";
    status.setText("@" + profile.optString("name") + "    ·    " + s);
    status.setTextColor(state.optBoolean("online") ? GREEN : DIM);
    results.removeAllViews();
    if (peers.isEmpty()) {
      LinearLayout empty = art.col();
      empty.setGravity(Gravity.CENTER);
      int p = art.d(20);
      empty.setPadding(p, p, p, p);
      empty.addView(art.banner(), MATCH_PARENT, art.d(136));
      art.gap(empty, 24);
      TextView title = art.text("Начните разговор", 23, INK, true);
      title.setGravity(Gravity.CENTER);
      empty.addView(title);
      art.gap(empty, 8);
      TextView hint =
          art.text(
              "Найдите собеседника по имени. После первого знакомства вы сможете общаться и через"
                  + " Wi-Fi без интернета.",
              16,
              DIM,
              false);
      hint.setGravity(Gravity.CENTER);
      empty.addView(hint);
      results.addView(empty, art.fill());
      return;
    }
    for (JSONObject p : peers.values()) results.addView(contactRow(p, false));
  }

  private View contactRow(JSONObject p, boolean found) {
    String id = p.optString("id"), name = p.optString("name");
    boolean online = p.optBoolean("online");
    LinearLayout l = art.row();
    l.setPadding(art.d(12), art.d(12), art.d(12), art.d(12));
    l.setBackground(art.press(0, 12));
    l.addView(art.avatar(name, online, 52));
    art.gap(l, 13);
    LinearLayout meta = art.col();
    meta.addView(art.line(name, 18, INK, true));
    art.gap(meta, 5);
    String preview = p.optString("last");
    if (preview.isEmpty()) preview = online ? "В сети" : "Сейчас не в сети";
    meta.addView(art.line(preview, 15, DIM, false));
    l.addView(meta, art.stretch());
    art.gap(l, 8);
    if (found) {
      l.addView(art.text(peers.containsKey(id) ? "Открыть" : "Написать", 14, PRIMARY, true));
    } else {
      LinearLayout side = art.col();
      side.setGravity(Gravity.END);
      if (p.optLong("at") > 0)
        side.addView(
            art.text(
                android.text.format.DateUtils.isToday(p.optLong("at"))
                    ? clock(p.optLong("at"))
                    : date(p.optLong("at")),
                12,
                DIM,
                false));
      if (p.optInt("unread") > 0) {
        art.gap(side, 5);
        TextView count = art.text("" + p.optInt("unread"), 13, PAPER, true);
        count.setGravity(Gravity.CENTER);
        count.setBackground(art.shape(PRIMARY, 18));
        count.setMinWidth(art.d(23));
        count.setMinHeight(art.d(23));
        count.setPadding(art.d(5), 0, art.d(5), 0);
        side.addView(count);
      } else if (p.optBoolean("waiting")) side.addView(art.text("В очереди", 12, PRIMARY, false));
      l.addView(side);
    }
    l.setOnClickListener(
        v -> {
          if (peers.containsKey(id)) openChat(id);
          else pair(id);
        });
    return l;
  }

  String clock(long millis) {
    return android.text.format.DateFormat.format("HH:mm", millis).toString();
  }

  String date(long millis) {
    return android.text.format.DateFormat.format("d MMM", millis).toString();
  }

  private void search() {
    if (!state.optBoolean("online")) {
      new AlertDialog.Builder(this)
          .setTitle("Каталог недоступен")
          .setMessage(
              "Для поиска новых собеседников нужно подключение к каталогу. Сохранённые чаты доступны в"
                  + " локальной сети.")
          .setPositiveButton("Настройки", (d, w) -> settings())
          .setNegativeButton("Закрыть", null)
          .show();
      return;
    }
    LinearLayout page = art.col();
    page.addView(bar("Новый чат"));
    LinearLayout body = art.col();
    int p = art.d(18);
    body.setPadding(p, art.d(10), p, p);
    search = art.input("Введите имя пользователя");
    search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    body.addView(search);
    art.gap(body, 10);
    searchNote = art.text("", 14, DIM, false);
    body.addView(searchNote);
    results = art.col();
    body.addView(scroll(results), art.fill());
    page.addView(body, art.fill());
    pairRef = "";
    search.addTextChangedListener(
        watch(
            () -> {
              ui.removeCallbacks(lookup);
              searchRef = "";
              results.removeAllViews();
              searchNote.setText("");
              ui.postDelayed(lookup, 120);
            }));
    search.setOnEditorActionListener(
        (v, a, k) -> {
          ui.removeCallbacks(lookup);
          find();
          hideKeyboard();
          return true;
        });
    show("search", page);
    focus(search);
  }

  static TextWatcher watch(Runnable action) {
    return new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

      public void onTextChanged(CharSequence s, int start, int before, int count) {}

      public void afterTextChanged(Editable s) {
        action.run();
      }
    };
  }

  private void find() {
    if (!screen.equals("search")) return;
    String q = search.getText().toString().trim();
    if (q.startsWith("@")) q = q.substring(1);
    if (q.isEmpty()) return;
    String query = q, ref = UUID.randomUUID().toString();
    searchRef = ref;
    searchNote.setText("Поиск…");
    io.execute(
        () -> {
          JSONObject r = call("find", "query", query, "ref", ref);
          if (r.has("error"))
            ui.post(
                () -> {
                  if (ref.equals(searchRef)) searchNote.setText(r.optString("error"));
                });
        });
  }

  private void pair(String id) {
    if (!pairRef.isEmpty()) return;
    String ref = UUID.randomUUID().toString();
    pairRef = ref;
    io.execute(
        () -> {
          JSONObject r = call("pair", "peer", id, "ref", ref);
          if (r.has("error"))
            ui.post(
                () -> {
                  pairRef = "";
                  toast(r.optString("error"));
                });
        });
    ui.postDelayed(
        () -> {
          if (pairRef.equals(ref) && screen.equals("search")) {
            pairRef = "";
            toast("Повторите подключение к каталогу");
          }
        },
        6000);
  }

  void settings() {
    load();
    LinearLayout page = art.col();
    page.addView(bar("Настройки"));
    LinearLayout body = art.box(LinearLayout.VERTICAL, 20);
    LinearLayout who = art.row();
    who.addView(art.avatar(profile.optString("name"), state.optBoolean("online"), 52));
    art.gap(who, 14);
    LinearLayout meta = art.col();
    meta.addView(art.line("@" + profile.optString("name"), 20, INK, true));
    art.gap(meta, 4);
    status = art.text(state.optString("status"), 14, DIM, false);
    meta.addView(status);
    who.addView(meta, art.stretch());
    body.addView(who);
    art.gap(body, 18);
    Switch local =
        toggle(
            body,
            "Только локальная сеть",
            "Искать знакомые устройства в Wi-Fi и отключиться от каталога.",
            profile.optBoolean("local"));
    Switch relay =
        toggle(
            body,
            "Резервный маршрут TURN",
            "Сначала пробуем соединиться напрямую. Если не получится, передаём зашифрованные"
                + " данные через сервер. История остаётся на устройствах.",
            profile.optBoolean("relay"));
    relay.setEnabled(!local.isChecked());
    Runnable mode =
        () -> {
          relay.setEnabled(!local.isChecked());
          JSONObject r = call("mode", "local", local.isChecked(), "relay", relay.isChecked());
          if (r.has("error")) toast(r.optString("error"));
        };
    local.setOnCheckedChangeListener((v, b) -> mode.run());
    relay.setOnCheckedChangeListener((v, b) -> mode.run());
    label(body, "Ссылка на каталог");
    EditText address = serverField();
    address.setText(profile.optString("invite"));
    address.setSelection(0);
    body.addView(address);
    art.gap(body, 10);
    LinearLayout actions = art.row();
    actions.addView(
        art.button(
            "Применить",
            true,
            () -> {
              JSONObject r =
                  call(
                      "configure",
                      "name",
                      profile.optString("name"),
                      "invite",
                      address.getText().toString().trim());
              if (r.has("error")) toast(r.optString("error"));
              else home();
            }),
        art.stretch());
    art.gap(actions, 10);
    actions.addView(
        art.button("Поделиться", false, () -> share(profile.optString("invite"))), art.stretch());
    body.addView(actions);
    label(body, "Мой открытый ключ");
    TextView key = art.mono(state.optString("id"), 13, PRIMARY);
    key.setTextIsSelectable(true);
    key.setHorizontallyScrolling(false);
    body.addView(key);
    label(body, "Фоновая доставка");
    body.addView(
        art.text(
            "Для получения сообщений оставьте службу «VOID на связи» включённой. После"
                + " принудительной остановки снова откройте приложение.",
            14,
            DIM,
            false));
    art.gap(body, 12);
    body.addView(
        art.button(
            "Настройки Android",
            false,
            () ->
                startActivity(
                    new Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())))));
    page.addView(scroll(body), art.fill());
    show("settings", page);
  }

  private Switch toggle(LinearLayout box, String label, String note, boolean enabled) {
    Switch sw = new Switch(this);
    sw.setText(label);
    sw.setTextSize(16);
    sw.setTypeface(art.strong);
    sw.setTextColor(INK);
    sw.setChecked(enabled);
    sw.setMinHeight(art.d(45));
    box.addView(sw, MATCH_PARENT, WRAP_CONTENT);
    box.addView(art.text(note, 14, DIM, false));
    art.gap(box, 12);
    return sw;
  }

  void openChat(String peer) {
    if (!peers.containsKey(peer)) return;
    if (chat != null) chat.saveDraft();
    visible(peer);
    call("open", "peer", peer);
    chat = new Chat(this, peer);
    show("thread", chat.page);
    chat.refresh();
  }

  boolean isCurrent(String peer) {
    return chat != null && chat.id.equals(peer) && foreground;
  }

  void back() {
    if (chat != null && media.isRecording()) {
      media.cancelRecording();
      return;
    }
    if (screen.equals("thread") || screen.equals("search") || screen.equals("settings")) home();
    else moveTaskToBack(true);
  }

  @Override
  public void onBackPressed() {
    back();
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (media != null) media.result(request, result, data);
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
    super.onRequestPermissionsResult(code, permissions, grants);
    if (media != null) media.permission(code);
  }

  void recording(boolean active) {
    if (chat != null) chat.recording(active);
  }
}
