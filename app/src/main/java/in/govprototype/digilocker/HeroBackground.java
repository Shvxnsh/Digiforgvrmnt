package in.govprototype.digilocker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class HeroBackground extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();

    HeroBackground(Context context) { super(context); }

    @Override protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        paint.setColor(MainActivity.PURPLE);
        shape.reset();
        shape.moveTo(0, 0);
        shape.lineTo(width, 0);
        shape.lineTo(width, height * .75f);
        shape.cubicTo(width * .70f, height * .97f, width * .40f, height * 1.03f, 0, height * .94f);
        shape.close();
        canvas.drawPath(shape, paint);
    }
}
