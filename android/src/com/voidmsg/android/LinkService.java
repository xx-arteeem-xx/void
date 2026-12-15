package com.voidmsg.android;

import android.app.*;
import android.content.*;
import android.net.*;
import android.net.nsd.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArraySet;
import org.json.*;

/** The visible foreground service owns presence independently of the activity. */
public final class LinkService extends Service {
  interface Listener {
    void changed(JSONObject event);
  }

  static final Set<Listener> listeners = new CopyOnWriteArraySet<>();
  static volatile String visiblePeer = "";
  static final Map<String, String> servers = new LinkedHashMap<>();
  private static volatile LinkService running;
  private static boolean pumping;
  private final Handler main = new Handler(Looper.getMainLooper());
  private NotificationManager notices;
  private NsdManager nsd;
  private ConnectivityManager connections;
  private NsdManager.RegistrationListener registration;
  private NsdManager.DiscoveryListener discovery;
  private final Map<String, NsdServiceInfo> seen = new HashMap<>();
  private final Set<String> known = new HashSet<>(), resolved = new HashSet<>();
  private final ArrayDeque<String> pending = new ArrayDeque<>();
  private final Map<String, String> names = new HashMap<>();
  private boolean resolving;
  private String self;
  private int port;
  private static final String TYPE = "_struna._tcp.";
  private Network lastNetwork;
  private final Runnable networkChange =
      () -> {
        if (running != this) return;
        Network current = connections.getActiveNetwork();
        if (Objects.equals(current, lastNetwork)) return;
        lastNetwork = current;
        Core.call("network", "peer", visiblePeer);
        stopDiscovery();
        seen.clear();
        resolved.clear();
        pending.clear();
        servers.clear();
        beginDiscovery();
      };
  private final ConnectivityManager.NetworkCallback networks =
      new ConnectivityManager.NetworkCallback() {
        private void refresh() {
          main.removeCallbacks(networkChange);
          main.postDelayed(networkChange, 500);
        }

        @Override
        public void onAvailable(Network n) {
          refresh();
        }

        @Override
        public void onLost(Network n) {
          refresh();
        }
      };

  @Override
  public void onCreate() {
    super.onCreate();
    running = this;
    notices = getSystemService(NotificationManager.class);
    notices.createNotificationChannel(
        new NotificationChannel("connection", "Фоновая связь", NotificationManager.IMPORTANCE_LOW));
    notices.createNotificationChannel(
        new NotificationChannel("messages", "Сообщения", NotificationManager.IMPORTANCE_DEFAULT));
    startForeground(
        1,
        new Notification.Builder(this, "connection")
            .setSmallIcon(R.drawable.notify)
            .setContentTitle("VOID на связи")
            .setContentText("Ожидание сообщений")
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(open(""))
            .build());
    Core.ensure(this);
    nsd = getSystemService(NsdManager.class);
    connections = getSystemService(ConnectivityManager.class);
    refreshContacts();
    beginDiscovery();
    try {
      lastNetwork = connections.getActiveNetwork();
      connections.registerDefaultNetworkCallback(networks, main);
    } catch (RuntimeException ignored) {
    }
    synchronized (LinkService.class) {
      if (!pumping) {
        pumping = true;
        Thread pump =
            new Thread(
                () -> {
                  while (true) {
                    JSONObject ev = Core.decode(Core.event());
                    LinkService svc = running;
                    if (svc != null && ev.has("t"))
                      svc.main.post(
                          () -> {
                            if (running == svc) svc.dispatch(ev);
                          });
                  }
                },
                "void-events");
        pump.setDaemon(true);
        pump.start();
      }
    }
  }

  private PendingIntent open(String peer) {
    Intent i =
        new Intent(this, MainActivity.class)
            .setAction("com.voidmsg.android.OPEN")
            .putExtra("peer", peer)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    i.setData(new Uri.Builder().scheme("void-open").authority("thread").appendPath(peer).build());
    return PendingIntent.getActivity(
        this, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }

  private void refreshContacts() {
    JSONObject s = Core.call("state");
    self = s.optString("id");
    port = s.optInt("port");
    JSONArray a = Core.array(s, "contacts");
    known.clear();
    names.clear();
    for (int i = 0; i < a.length(); i++) {
      JSONObject p = a.optJSONObject(i);
      if (p != null) {
        String id = p.optString("id");
        known.add(id);
        names.put(id, p.optString("name"));
        queue(id);
      }
    }
    if (s.optJSONObject("profile") != null && s.optJSONObject("profile").optBoolean("registered"))
      getSharedPreferences("ui", 0).edit().putBoolean("registered", true).apply();
  }

  private void dispatch(JSONObject ev) {
    String t = ev.optString("t"), p = ev.optString("peer");
    if (t.equals("state") || t.equals("presence") || t.equals("paired")) refreshContacts();
    if (t.equals("incoming") && !p.equals(visiblePeer)) {
      Notification n =
          new Notification.Builder(this, "messages")
              .setSmallIcon(R.drawable.notify)
              .setContentTitle(names.getOrDefault(p, "VOID"))
              .setContentText(ev.optString("info"))
              .setAutoCancel(true)
              .setVisibility(Notification.VISIBILITY_PRIVATE)
              .setContentIntent(open(p))
              .build();
      notices.notify(p, 2, n);
    }
    for (Listener l : listeners) l.changed(ev);
  }

  private void beginDiscovery() {
    if (nsd == null || port == 0) return;
    if (registration == null) {
      NsdServiceInfo i = new NsdServiceInfo();
      i.setServiceName("st-" + self);
      i.setServiceType(TYPE);
      i.setPort(port);
      NsdManager.RegistrationListener r =
          new NsdManager.RegistrationListener() {
            public void onServiceRegistered(NsdServiceInfo i) {}

            public void onRegistrationFailed(NsdServiceInfo i, int e) {
              main.post(
                  () -> {
                    if (registration == this) {
                      registration = null;
                      main.postDelayed(retryDiscovery, 3000);
                    }
                  });
            }

            public void onServiceUnregistered(NsdServiceInfo i) {}

            public void onUnregistrationFailed(NsdServiceInfo i, int e) {}
          };
      registration = r;
      try {
        nsd.registerService(i, NsdManager.PROTOCOL_DNS_SD, r);
      } catch (RuntimeException e) {
        registration = null;
        main.postDelayed(retryDiscovery, 3000);
      }
    }
    if (discovery != null) return;
    NsdManager.DiscoveryListener d =
        new NsdManager.DiscoveryListener() {
          public void onDiscoveryStarted(String t) {}

          public void onStartDiscoveryFailed(String t, int e) {
            main.post(
                () -> {
                  if (discovery == this) {
                    discovery = null;
                    main.postDelayed(retryDiscovery, 3000);
                  }
                });
          }

          public void onStopDiscoveryFailed(String t, int e) {}

          public void onDiscoveryStopped(String t) {}

          public void onServiceFound(NsdServiceInfo i) {
            main.post(
                () -> {
                  if (discovery != this) return;
                  String id = peer(i);
                  if (id.isEmpty() || id.equals(self)) return;
                  seen.put(id, i);
                  queue(id);
                });
          }

          public void onServiceLost(NsdServiceInfo i) {
            main.post(
                () -> {
                  if (discovery != this) return;
                  String id = peer(i);
                  seen.remove(id);
                  resolved.remove(id);
                  if (servers.remove(id) != null) dispatch(Core.json("t", "servers"));
                  if (known.contains(id)) Core.call("lan", "peer", id, "address", "");
                });
          }
        };
    discovery = d;
    try {
      nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, d);
    } catch (RuntimeException e) {
      discovery = null;
      main.postDelayed(retryDiscovery, 3000);
    }
  }

  private final Runnable retryDiscovery =
      () -> {
        if (running == this) beginDiscovery();
      };

  private String peer(NsdServiceInfo i) {
    String n = i.getServiceName();
    if (n == null || n.length() < 46) return "";
    if (n.startsWith("pc-")) return n.substring(0, 46);
    return n.startsWith("st-") ? n.substring(3, 46) : "";
  }

  private void queue(String id) {
    if ((!known.contains(id) && !id.startsWith("pc-"))
        || !seen.containsKey(id)
        || resolved.contains(id)
        || pending.contains(id)) return;
    pending.add(id);
    resolveNext();
  }

  private void resolveNext() {
    if (resolving || pending.isEmpty() || running != this) return;
    String id = pending.remove();
    NsdServiceInfo i = seen.get(id);
    if (i == null) {
      resolveNext();
      return;
    }
    resolving = true;
    resolved.add(id);
    try {
      nsd.resolveService(
          i,
          new NsdManager.ResolveListener() {
            public void onServiceResolved(NsdServiceInfo info) {
              main.post(
                  () -> {
                    resolving = false;
                    if (running != LinkService.this) return;
                    if (seen.get(id) == i && info.getHost() != null && info.getPort() > 0) {
                      String host = info.getHost().getHostAddress();
                      if (host.contains(":")) host = "[" + host + "]";
                      if (id.startsWith("pc-")) {
                        servers.put(
                            id, "void://" + host + ":" + info.getPort() + "/" + id.substring(3));
                        dispatch(Core.json("t", "servers"));
                      } else Core.call("lan", "peer", id, "address", host + ":" + info.getPort());
                    } else {
                      resolved.remove(id);
                      queue(id);
                    }
                    resolveNext();
                  });
            }

            public void onResolveFailed(NsdServiceInfo i, int err) {
              main.post(
                  () -> {
                    resolving = false;
                    main.postDelayed(
                        () -> {
                          resolved.remove(id);
                          queue(id);
                        },
                        3000);
                    resolveNext();
                  });
            }
          });
    } catch (RuntimeException e) {
      resolving = false;
      resolved.remove(id);
      main.postDelayed(() -> queue(id), 3000);
      resolveNext();
    }
  }

  private void stopDiscovery() {
    if (discovery != null) {
      try {
        nsd.stopServiceDiscovery(discovery);
      } catch (RuntimeException ignored) {
      }
      discovery = null;
    }
  }

  @Override
  public int onStartCommand(Intent i, int flags, int id) {
    return START_STICKY;
  }

  @Override
  public IBinder onBind(Intent i) {
    return null;
  }

  @Override
  public void onDestroy() {
    running = null;
    main.removeCallbacksAndMessages(null);
    stopDiscovery();
    if (registration != null) {
      try {
        nsd.unregisterService(registration);
      } catch (RuntimeException ignored) {
      }
    }
    try {
      connections.unregisterNetworkCallback(networks);
    } catch (RuntimeException ignored) {
    }
    super.onDestroy();
  }
}
