package com.voidmsg.android;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

class Art {
  static final int PAPER = 0xFF0B0C0E,
      SURFACE = 0xFF15171A,
      INK = 0xFFF2F2EE,
      DIM = 0xFFA3A7AD,
      PRIMARY = 0xFFFFD35C,
      SOFT = 0xFF29261D,
      BORDER = 0xFF35383E,
      GREEN = 0xFF78D7AF,
      WHITE = Color.WHITE,
      RED = 0xFFFF8585;
  final Context c;
  final Typeface mono, body, strong;

  Art(Context context) {
    c = context;
    mono = c.getResources().getFont(R.font.jetbrains_mono_variable);
    body = c.getResources().getFont(R.font.inter_variable);
    strong = Typeface.create(body, Typeface.BOLD);
  }

  TextView mono(String value, int size, int color) {
    TextView view = text(value, size, color, false);
    view.setTypeface(mono);
    return view;
  }

  GradientDrawable bubble(boolean outgoing) {
    GradientDrawable g = shape(outgoing ? 0xFF332C1D : 0xFF1B1E22, 0);
    float r = d(15), a = outgoing ? r : d(4), b = outgoing ? d(4) : r;
    g.setCornerRadii(new float[] {r,r,r,r,b,b,a,a});
    if (outgoing) g.setStroke(1, 0xFF655329);
    return g;
  }

  int d(int n) {
    return Math.round(c.getResources().getDisplayMetrics().density * n);
  }

  LinearLayout box(int orient, int padding) {
    LinearLayout l = new LinearLayout(c);
    l.setOrientation(orient);
    l.setPadding(d(padding), d(padding), d(padding), d(padding));
    return l;
  }

  LinearLayout col() {
    return box(LinearLayout.VERTICAL, 0);
  }

  LinearLayout row() {
    LinearLayout r = box(LinearLayout.HORIZONTAL, 0);
    r.setGravity(Gravity.CENTER_VERTICAL);
    return r;
  }

  LinearLayout.LayoutParams lp(int w, int h) {
    return new LinearLayout.LayoutParams(w, h);
  }

  LinearLayout.LayoutParams stretch() {
    return new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
  }

  LinearLayout.LayoutParams fill() {
    return new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1);
  }

  void gap(LinearLayout box, int n) {
    box.addView(new Space(c), d(n), d(n));
  }

  GradientDrawable shape(int color, int radius) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(d(radius));
    return g;
  }

  Drawable press(int color, int radius) {
    return new RippleDrawable(
        ColorStateList.valueOf(0x35FFD35C), shape(color, radius), shape(WHITE, radius));
  }

  TextView text(String s, int size, int color, boolean bold) {
    TextView t = new TextView(c);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setIncludeFontPadding(false);
    t.setTypeface(bold ? strong : body);
    t.setLineSpacing(d(2), 1);
    return t;
  }

  TextView line(String s, int size, int color, boolean bold) {
    TextView v = text(s, size, color, bold);
    v.setSingleLine(true);
    v.setEllipsize(TextUtils.TruncateAt.END);
    return v;
  }

  TextView button(String s, boolean solid, Runnable f) {
    TextView t = text(s, 16, solid ? PAPER : PRIMARY, true);
    t.setGravity(Gravity.CENTER);
    t.setPadding(d(12), d(13), d(12), d(13));
    t.setMinHeight(d(54));
    t.setBackground(press(solid ? PRIMARY : SOFT, 12));
    t.setOnClickListener(v -> f.run());
    return t;
  }

  EditText input(String hint) {
    EditText e = new EditText(c);
    e.setHint(hint);
    e.setTextSize(16);
    e.setSingleLine();
    e.setTextColor(INK);
    e.setHintTextColor(DIM);
    e.setTypeface(body);
    GradientDrawable bg = shape(SURFACE, 12);
    bg.setStroke(d(1), BORDER);
    GradientDrawable active = shape(SURFACE, 12);
    active.setStroke(d(1), PRIMARY);
    StateListDrawable outline = new StateListDrawable();
    outline.addState(new int[] {android.R.attr.state_focused}, active);
    outline.addState(new int[] {}, bg);
    e.setBackground(outline);
    e.setMinHeight(d(54));
    e.setPadding(d(16), d(11), d(16), d(11));
    return e;
  }

  TextView avatar(String name, boolean online, int size) {
    int[] colors = {0xFFFFD35C, 0xFFA6C7FF, 0xFF91DABC, 0xFFD8B8F8, 0xFFFFAB91, 0xFFBFD581};
    String a =
        name.isEmpty()
            ? "?"
            : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT);
    TextView t =
        new TextView(c) {
          protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (online) {
              Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
              p.setColor(PAPER);
              int x = getWidth() - d(6), y = getHeight() - d(7);
              canvas.drawCircle(x, y, d(7), p);
              p.setColor(GREEN);
              canvas.drawCircle(x, y, d(5), p);
            }
          }
        };
    t.setText(a);
    t.setTextSize(size * 0.42f);
    t.setGravity(Gravity.CENTER);
    int tint = colors[Math.floorMod(name.hashCode(), colors.length)];
    t.setTextColor(tint);
    t.setTypeface(mono);
    t.setBackground(shape((tint & 0xFFFFFF) | 0x26000000, size / 3));
    t.setLayoutParams(lp(d(size), d(size)));
    return t;
  }

  View icon(String kind, String label, int color, int bg, Runnable f) {
    Symbol v = new Symbol(c, kind, color);
    v.setContentDescription(label);
    v.setBackground(press(bg, 14));
    v.setLayoutParams(lp(d(46), d(46)));
    v.setOnClickListener(x -> f.run());
    return v;
  }

  static final class Symbol extends View {
    String kind;
    int color;

    Symbol(Context c, String kind, int color) {
      super(c);
      this.kind = kind;
      this.color = color;
    }

    void change(String s, String label) {
      kind = s;
      setContentDescription(label);
      invalidate();
    }

    @Override
    protected void onDraw(Canvas g) {
      super.onDraw(g);
      float scale = Math.min(getWidth(), getHeight()) / 44f;
      g.translate(getWidth() / 2f, getHeight() / 2f);
      g.scale(scale, scale);
      g.translate(-12, -12);
      Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      p.setColor(color);
      p.setStrokeWidth(1.95f);
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeJoin(Paint.Join.ROUND);
      p.setStyle(Paint.Style.STROKE);
      Path h = new Path();
      switch (kind) {
        case "add":
          g.drawLine(4, 12, 20, 12, p);
          g.drawLine(12, 4, 12, 20, p);
          break;
        case "search":
          g.drawCircle(10, 10, 7, p);
          g.drawLine(15, 15, 21, 21, p);
          break;
        case "profile":
          g.drawCircle(12, 8, 4, p);
          g.drawArc(4, 14, 20, 27, 180, 180, false, p);
          break;
        case "settings":
          for (int i = 0; i < 3; i++) {
            float y = 5 + i * 7, x = i == 1 ? 15 : 9;
            g.drawLine(3, y, x - 3, y, p);
            g.drawLine(x + 3, y, 21, y, p);
            g.drawCircle(x, y, 2.7f, p);
          }
          break;
        case "back":
          g.drawLine(4, 12, 20, 12, p);
          h.moveTo(11, 5);
          h.lineTo(4, 12);
          h.lineTo(11, 19);
          g.drawPath(h, p);
          break;
        case "close":
          g.drawLine(6, 6, 18, 18, p);
          g.drawLine(18, 6, 6, 18, p);
          break;
        case "more":
          p.setStyle(Paint.Style.FILL);
          for (int i = 0; i < 3; i++) g.drawCircle(12, 5 + i * 7, 1.8f, p);
          break;
        case "send":
          p.setStyle(Paint.Style.FILL);
          h.moveTo(3, 3);
          h.lineTo(22, 12);
          h.lineTo(3, 21);
          h.lineTo(5, 13.2f);
          h.lineTo(14, 12);
          h.lineTo(5, 10.8f);
          h.close();
          g.drawPath(h, p);
          break;
        case "mic":
          g.drawRoundRect(8.5f, 2, 15.5f, 15, 4, 4, p);
          g.drawArc(5, 5, 19, 19, 0, 180, false, p);
          g.drawLine(12, 19, 12, 22, p);
          break;
        case "smile":
          g.drawCircle(12, 12, 9, p);
          g.drawArc(7, 8, 17, 17, 30, 120, false, p);
          g.drawPoint(9, 9, p);
          g.drawPoint(15, 9, p);
          break;
        case "attach":
          g.rotate(42, 12, 12);
          h.moveTo(5, 10);
          h.lineTo(5, 15);
          h.cubicTo(5, 24, 19, 24, 19, 15);
          h.lineTo(19, 6);
          h.cubicTo(19, -1, 9, -1, 9, 6);
          h.lineTo(9, 15);
          h.cubicTo(9, 19, 15, 19, 15, 15);
          h.lineTo(15, 6);
          g.drawPath(h, p);
          break;
        case "photo":
          g.drawRoundRect(2, 3, 22, 21, 4, 4, p);
          g.drawCircle(8, 9, 2, p);
          h.moveTo(4, 19);
          h.lineTo(10, 13);
          h.lineTo(13, 16);
          h.lineTo(17, 12);
          h.lineTo(22, 17);
          g.drawPath(h, p);
          break;
        case "video":
          g.drawRoundRect(2, 5, 16, 19, 3, 3, p);
          h.moveTo(16, 10);
          h.lineTo(22, 6);
          h.lineTo(22, 18);
          h.lineTo(16, 14);
          g.drawPath(h, p);
          break;
        case "file":
          h.moveTo(14, 2);
          h.lineTo(5, 2);
          h.lineTo(5, 22);
          h.lineTo(19, 22);
          h.lineTo(19, 7);
          h.close();
          h.moveTo(14, 2);
          h.lineTo(14, 8);
          h.lineTo(19, 8);
          g.drawPath(h, p);
          g.drawLine(9, 13, 15, 13, p);
          g.drawLine(9, 17, 13, 17, p);
          break;
        case "location":
          h.moveTo(12, 22);
          h.cubicTo(2, 11, 3, 2, 12, 2);
          h.cubicTo(21, 2, 22, 11, 12, 22);
          g.drawPath(h, p);
          g.drawCircle(12, 10, 3, p);
          break;
        case "poll":
          g.drawRoundRect(2, 2, 22, 22, 5, 5, p);
          g.drawLine(7, 12, 7, 17, p);
          g.drawLine(12, 7, 12, 17, p);
          g.drawLine(17, 10, 17, 17, p);
          break;
        case "play":
          p.setStyle(Paint.Style.FILL);
          h.moveTo(7, 3);
          h.lineTo(21, 12);
          h.lineTo(7, 21);
          h.close();
          g.drawPath(h, p);
          break;
        case "stop":
          p.setStyle(Paint.Style.FILL);
          g.drawRoundRect(5, 5, 19, 19, 3, 3, p);
          break;
        case "link":
          g.drawArc(1, 1, 23, 23, 223, 94, false, p);
          g.drawArc(5, 6, 19, 20, 223, 94, false, p);
          g.drawArc(9, 11, 15, 17, 223, 94, false, p);
          p.setStyle(Paint.Style.FILL);
          g.drawCircle(12, 18, 1.7f, p);
          break;
        case "copy":
          g.drawRoundRect(8, 8, 21, 22, 3, 3, p);
          h.moveTo(4, 16);
          h.lineTo(3, 16);
          h.lineTo(3, 3);
          h.lineTo(15, 3);
          h.lineTo(15, 4);
          g.drawPath(h, p);
          break;
      }
    }
  }

  // The seven-row lettering stays integral at any density.
  private static final int[][] LETTERS = {
    {17,17,17,17,17,10,4}, {14,17,17,17,17,17,14},
    {31,4,4,4,4,4,31}, {30,17,17,17,17,17,30}
  };

  View banner() {
    return new View(c) {
      final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      { setContentDescription("VOID"); }

      @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float step = Math.max(2, (float) Math.floor(Math.min(w / 40, h / 20)));
        float left = (w - step * 26) / 2f, top = h * .33f - step * 3.5f;
        p.setColor(PRIMARY);
        for (int n = 0; n < LETTERS.length; n++) {
          for (int y = 0; y < 7; y++) {
            for (int x = 0; x < 5; x++) {
              if ((LETTERS[n][y] & (16 >> x)) == 0) continue;
              float l = left + (n * 7 + x) * step, t = top + y * step;
              canvas.drawRect(l, t, l + step * .88f, t + step * .88f, p);
            }
          }
        }
        // Two packet streams cross below the wordmark.
        for (int i = 0; i <= 82; i++) {
          float u = i / 82f, x = w * u;
          double phase = 2 * Math.PI * u;
          for (int k = -5; k <= 5; k++) {
            float y = h * (.76f + k * .023f
                + .10f * (float) Math.sin(phase * 1.65 + k * .21)
                + .04f * (float) Math.sin(phase * 3.5 - k * .13));
            float fade = (float) Math.sin(Math.PI * u);
            p.setAlpha((int) ((k == 0 ? 245 : 98 - 13 * Math.abs(k)) * fade));
            canvas.drawCircle(x, y, step * (k == 0 ? .19f : .115f), p);
            if (k == 0 && (i == 20 || i == 63)) {
              p.setAlpha(255);
              canvas.drawRect(x - step * .42f, y - step * .42f, x + step * .42f, y + step * .42f, p);
            }
          }
        }
      }
    };
  }
}
