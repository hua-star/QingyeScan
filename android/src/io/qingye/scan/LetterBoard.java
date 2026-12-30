package io.qingye.scan;

import android.graphics.*;
import android.view.*;
import java.util.*;

final class LetterBoard extends Board {
  final PhotoEdit editor;
  final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
  final RectF region = new RectF();
  boolean manual, drag, moved, show = true;
  float startX, startY;

  LetterBoard(Main a, PhotoEdit editor) {
    super(a, editor.image);
    this.editor = editor;
    setContentDescription("双指缩放图片，轻点文字框选择一行，或在手动框选模式拖动选字");
  }

  RectF displayed(Rect r) {
    return new RectF(
        box.left + r.left * box.width() / image.getWidth(),
        box.top + r.top * box.height() / image.getHeight(),
        box.left + r.right * box.width() / image.getWidth(),
        box.top + r.bottom * box.height() / image.getHeight());
  }

  @Override
  protected void onDraw(Canvas c) {
    super.onDraw(c);
    if (!show) return;
    c.save();
    c.clipRect(box);
    brush.setStrokeWidth(dp(1.2f));
    if (!manual)
      for (PhotoEdit.Target line : editor.lines) {
        RectF r = displayed(line.rect);
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(line.dirty ? 0x16f1972d : 0x0f008562);
        c.drawRoundRect(r, dp(2), dp(2), brush);
        brush.setStyle(Paint.Style.STROKE);
        brush.setColor(line.dirty ? 0xf0cc662a : 0xb0088062);
        c.drawRoundRect(r, dp(2), dp(2), brush);
      }
    if (drag) {
      brush.setStyle(Paint.Style.FILL);
      brush.setColor(0x30028762);
      c.drawRect(region, brush);
      brush.setStyle(Paint.Style.STROKE);
      brush.setStrokeWidth(dp(2));
      brush.setColor(0xff07765a);
      c.drawRect(region, brush);
    }
    c.restore();
  }

  private float inside(float v, float min, float max) {
    return Math.max(min, Math.min(max, v));
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (editor.a.busy || box.width() <= 0 || !show) return true;
    int action = e.getActionMasked();
    float x = e.getX(), y = e.getY();
    if (action == MotionEvent.ACTION_DOWN) {
      startX = inside(x, box.left, box.right);
      startY = inside(y, box.top, box.bottom);
      moved = false;
      drag = manual;
      region.set(startX, startY, startX, startY);
    }
    if (e.getPointerCount() > 1 || action == MotionEvent.ACTION_CANCEL) {
      moved = true;
      drag = false;
      invalidate();
    }
    if (drag) {
      x = inside(x, box.left, box.right);
      y = inside(y, box.top, box.bottom);
      region.set(
          Math.min(x, startX), Math.min(y, startY), Math.max(x, startX), Math.max(y, startY));
      invalidate();
      if (action == MotionEvent.ACTION_UP) {
        drag = false;
        float sx = image.getWidth() / box.width(), sy = image.getHeight() / box.height();
        Rect select =
            new Rect(
                Math.round((region.left - box.left) * sx),
                Math.round((region.top - box.top) * sy),
                Math.round((region.right - box.left) * sx),
                Math.round((region.bottom - box.top) * sy));
        if (select.width() >= 4 && select.height() >= 4)
          editor.select(new PhotoEdit.Target(select, ""), true);
        else editor.a.toast("拖动框住要改的字，上下各留一点背景");
      }
      return true;
    }
    if (Math.hypot(x - startX, y - startY) > dp(7)) moved = true;
    if (action == MotionEvent.ACTION_UP && !moved && !manual && box.contains(x, y)) {
      PhotoEdit.Target winner = null;
      float best = Float.MAX_VALUE;
      for (PhotoEdit.Target line : editor.lines) {
        RectF r = displayed(line.rect);
        float distance = Math.abs(y - r.centerY()) + .08f * Math.abs(x - r.centerX());
        if (r.contains(x, y)) distance -= dp(12);
        r.inset(-dp(6), -dp(6));
        if (r.contains(x, y) && distance < best) {
          winner = line;
          best = distance;
        }
      }
      if (winner != null) editor.select(winner, false);
      else editor.a.toast("没框住的字，可用下方「手动框选」");
    }
    return super.onTouchEvent(e);
  }
}
