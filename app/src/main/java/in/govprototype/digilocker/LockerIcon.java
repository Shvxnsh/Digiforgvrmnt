package in.govprototype.digilocker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class LockerIcon extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final String symbol;

    LockerIcon(Context context, String symbol, int color) {
        super(context);
        this.symbol = symbol;
        paint.setColor(color);
        paint.setStrokeWidth(1.75f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        float side = Math.min(getWidth(), getHeight());
        canvas.save();
        canvas.translate((getWidth() - side) / 2, (getHeight() - side) / 2);
        canvas.scale(side / 28f, side / 28f);
        switch (symbol) {
            case "search" -> {
                canvas.drawCircle(12, 12, 6.7f, paint);
                canvas.drawLine(17, 17, 23, 23, paint);
            }
            case "profile" -> {
                canvas.drawCircle(14, 9, 4, paint);
                canvas.drawArc(6, 14, 22, 28, 192, 156, false, paint);
            }
            case "issued" -> {
                canvas.drawCircle(14, 11, 7, paint);
                canvas.drawCircle(14, 11, 4.2f, paint);
                polyline(canvas, 9, 17, 6, 23, 10.5f, 22, 12.5f, 25, 15, 18);
                polyline(canvas, 18.5f, 17, 22, 23, 18, 22, 16.5f, 25, 15, 20);
            }
            case "home" -> {
                polyline(canvas, 4, 8, 4, 22, 23, 22, 23, 10, 16, 4, 9, 4, 9, 7);
                canvas.drawRoundRect(7, 12, 18, 19, 3, 3, paint);
                canvas.drawLine(12.5f, 15, 12.5f, 17, paint);
            }
            case "add" -> {
                canvas.drawCircle(14, 14, 9.7f, paint);
                canvas.drawLine(9, 14, 19, 14, paint);
                canvas.drawLine(14, 9, 14, 19, paint);
            }
            case "folder" -> polyline(canvas, 3, 8, 11, 8, 14, 11, 25, 11, 25, 23, 3, 23, 3, 8);
            case "lock" -> {
                canvas.drawArc(8, 4, 20, 17, 180, 180, false, paint);
                canvas.drawRoundRect(6, 10, 22, 24, 3, 3, paint);
                canvas.drawLine(14, 15, 14, 19, paint);
            }
            case "refresh" -> {
                canvas.drawArc(5, 5, 23, 23, 15, 310, false, paint);
                polyline(canvas, 22, 4, 22, 11, 15, 11);
            }
            case "pages" -> {
                canvas.drawRoundRect(5, 5, 23, 12, 1.5f, 1.5f, paint);
                canvas.drawRoundRect(5, 16, 23, 23, 1.5f, 1.5f, paint);
            }
            case "share", "switch" -> {
                canvas.drawCircle(6, 14, 2.8f, paint);
                canvas.drawCircle(22, 6, 2.8f, paint);
                canvas.drawCircle(22, 22, 2.8f, paint);
                canvas.drawLine(9, 13, 19, 7, paint);
                canvas.drawLine(9, 15, 19, 21, paint);
            }
            case "logout" -> {
                polyline(canvas, 12, 5, 5, 5, 5, 23, 12, 23);
                polyline(canvas, 10, 14, 24, 14, 19, 9);
                canvas.drawLine(24, 14, 19, 19, paint);
            }
            case "phone" -> {
                canvas.drawRoundRect(7, 3, 21, 25, 3, 3, paint);
                canvas.drawCircle(14, 12, 2, paint);
                canvas.drawLine(12, 21, 16, 21, paint);
            }
            case "pin" -> {
                path.reset();
                path.moveTo(14, 25);
                path.cubicTo(11, 21, 6, 16, 6, 11);
                path.cubicTo(6, 6, 9, 3, 14, 3);
                path.cubicTo(19, 3, 22, 6, 22, 11);
                path.cubicTo(22, 16, 17, 21, 14, 25);
                path.close();
                canvas.drawPath(path, paint);
                canvas.drawCircle(14, 11, 2.5f, paint);
            }
            default -> {
                canvas.drawRoundRect(3, 6, 25, 22, 3, 3, paint);
                canvas.drawCircle(9, 12, 2, paint);
                canvas.drawArc(5.5f, 14, 12.5f, 20, 190, 160, false, paint);
                canvas.drawLine(15, 11, 22, 11, paint);
                canvas.drawLine(15, 15, 22, 15, paint);
                canvas.drawLine(15, 18, 19, 18, paint);
            }
        }
        canvas.restore();
    }

    private void polyline(Canvas canvas, float... points) {
        path.reset();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        canvas.drawPath(path, paint);
    }
}
