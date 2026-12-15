package com.voidmsg.android;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class Sticker extends View {
  private static final String[] titles = {
    "Улыбка", "Влюблённость", "Смех", "Сон", "Удивление", "Слёзы", "Круто", "Сердитый"
  };
  private static final int[] fur = {
    0xFFF9BD4F, 0xFFFFADBD, 0xFF9DDBCB, 0xFFC6B6F9, 0xFFFFC894, 0xFFAECEFF, 0xFFB4E37A, 0xFFFF8976
  };
  private final int face;

  Sticker(Context c, int face) {
    super(c);
    this.face = Math.floorMod(face, 8);
    setContentDescription(titles[this.face]);
  }

  private void heart(Canvas g, Paint p, float x, float y) {
    g.save();
    g.translate(x, y);
    Path h = new Path();
    h.moveTo(0, 10);
    h.cubicTo(-22, -7, -4, -15, 0, -6);
    h.cubicTo(4, -15, 22, -7, 0, 10);
    p.setColor(0xFFE33766);
    p.setStyle(Paint.Style.FILL);
    g.drawPath(h, p);
    g.restore();
  }

  @Override
  protected void onDraw(Canvas g) {
    super.onDraw(g);
    float scale = Math.min(getWidth(), getHeight()) / 120f;
    g.translate((getWidth() - 120 * scale) / 2, (getHeight() - 120 * scale) / 2);
    g.scale(scale, scale);
    int dark = 0xFF352A46;
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);
    Path head = new Path();
    head.moveTo(14, 66);
    head.lineTo(17, 19);
    head.quadTo(18, 10, 25, 15);
    head.lineTo(46, 31);
    head.quadTo(60, 27, 74, 31);
    head.lineTo(95, 15);
    head.quadTo(102, 10, 103, 19);
    head.lineTo(106, 66);
    head.cubicTo(117, 119, 3, 119, 14, 66);
    head.close();
    p.setColor(fur[face]);
    g.drawPath(head, p);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(4);
    p.setColor(dark);
    g.drawPath(head, p);
    for (int i = 0; i < 2; i++) {
      int x = i == 0 ? 39 : 81;
      p.setStyle(Paint.Style.FILL);
      p.setColor(0x66F07879);
      g.drawOval(x - 10, 69, x + 10, 78, p);
      p.setColor(dark);
      if (face == 1) heart(g, p, x, 58);
      else if (face == 2 || face == 3) {
        p.setStyle(Paint.Style.STROKE);
        g.drawArc(x - 8, 53, x + 8, 65, face == 3 ? 0 : 180, 180, false, p);
      } else if (face == 6) {
        g.drawRoundRect(x - 16, 49, x + 16, 69, 7, 7, p);
        g.drawRect(39, 51, 81, 55, p);
        p.setColor(Color.WHITE);
        p.setStrokeWidth(2);
        g.drawLine(x - 8, 61, x - 1, 54, p);
      } else {
        g.drawOval(x - 4, 52, x + 4, 65, p);
        if (face == 5) {
          p.setColor(0xFF4FADFF);
          g.drawRoundRect(x - 5, 65, x + 5, 91, 5, 5, p);
        }
        if (face == 7) g.drawLine(x - 9, 43 + (i * 8), x + 9, 51 - (i * 8), p);
      }
    }
    p.setColor(dark);
    p.setStyle(Paint.Style.FILL);
    g.drawOval(56, 64, 64, 69, p);
    if (face == 4 || face == 2) {
      g.drawOval(50, 72, 70, face == 2 ? 94 : 88, p);
      p.setColor(0xFFFF829C);
      g.drawOval(54, 81, 66, face == 2 ? 91 : 87, p);
    } else {
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(3.5f);
      if (face == 7 || face == 5) g.drawArc(51, 76, 69, 88, 192, 156, false, p);
      else {
        g.drawArc(46, 65, 60, 79, 0, 173, false, p);
        g.drawArc(60, 65, 74, 79, 7, 173, false, p);
      }
    }
    if (face == 3) {
      p.setStyle(Paint.Style.FILL);
      p.setTextSize(23);
      p.setFakeBoldText(true);
      g.drawText("z", 78, 30, p);
      g.drawText("Z", 96, 18, p);
    }
  }
}
