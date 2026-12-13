package in.govprototype.digilocker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

final class ZoomImageView extends View {
    private final RectF box = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint paper = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path sheet = new android.graphics.Path();
    private final ScaleGestureDetector pinch;
    private final GestureDetector gestures;
    private Bitmap bitmap;
    private float scale = 1;
    private float offsetX;
    private float offsetY;

    ZoomImageView(Context context) {
        super(context);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                zoom(scale * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onDoubleTap(MotionEvent event) {
                zoom(scale > 1.01f ? 1 : 2.4f, event.getX(), event.getY());
                return true;
            }
            @Override public boolean onScroll(MotionEvent first, MotionEvent now, float dx, float dy) {
                if (pinch.isInProgress() || now.getPointerCount() > 1) return false;
                offsetX -= dx;
                offsetY -= dy;
                constrain();
                invalidate();
                return true;
            }
        });
    }

    void setBitmap(Bitmap bitmap) {
        this.bitmap = bitmap;
        resetZoom();
    }

    void resetZoom() {
        scale = 1;
        offsetX = 0;
        offsetY = 0;
        invalidate();
    }

    private void zoom(float requested, float focusX, float focusY) {
        float next = Math.min(5, Math.max(1, requested));
        float ratio = next / scale;
        float x = focusX - getWidth() / 2f;
        offsetX = x - (x - offsetX) * ratio;
        if (bitmap != null) {
            float center = centerY(scale);
            offsetY = focusY - centerY(next) - (focusY - center - offsetY) * ratio;
        }
        scale = next;
        constrain();
        invalidate();
    }

    private void constrain() {
        if (bitmap == null) return;
        float fit = fit();
        float maxX = Math.max(0, (bitmap.getWidth() * fit * scale - getWidth()) / 2f);
        float maxY = Math.max(0, (bitmap.getHeight() * fit * scale - getHeight()) / 2f);
        offsetX = Math.max(-maxX, Math.min(maxX, offsetX));
        offsetY = Math.max(-maxY, Math.min(maxY, offsetY));
    }

    private float fit() {
        return Math.min((float) getWidth() / bitmap.getWidth(), (float) getHeight() / bitmap.getHeight());
    }

    private float centerY(float zoom) {
        return Math.min(getHeight(), bitmap.getHeight() * fit() * zoom) / 2f;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (bitmap == null) return;
        float factor = fit() * scale;
        float width = bitmap.getWidth() * factor;
        float height = bitmap.getHeight() * factor;
        float left = (getWidth() - width) / 2 + offsetX;
        float top = centerY(scale) - height / 2 + offsetY;
        box.set(left, top, left + width, top + height);
        float radius = getResources().getDisplayMetrics().density * 5;
        paper.setColor(0x26000000);
        canvas.drawRoundRect(box.left, box.top + 2, box.right, box.bottom + 4, radius, radius, paper);
        sheet.reset();
        sheet.addRoundRect(box, radius, radius, android.graphics.Path.Direction.CW);
        int saved = canvas.save();
        canvas.clipPath(sheet);
        canvas.drawColor(android.graphics.Color.WHITE);
        canvas.drawBitmap(bitmap, null, box, paint);
        canvas.restoreToCount(saved);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        gestures.onTouchEvent(event);
        if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }
}
