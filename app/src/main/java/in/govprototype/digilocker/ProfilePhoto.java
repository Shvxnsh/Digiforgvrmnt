package in.govprototype.digilocker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class ProfilePhoto {
    private final Context context;
    private final AtomicFile file;

    ProfilePhoto(Context context) {
        this.context = context.getApplicationContext();
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "profile-photo.jpg"));
    }

    Bitmap read() {
        try (InputStream input = file.openRead()) {
            return BitmapFactory.decodeStream(input);
        } catch (IOException error) {
            return null;
        }
    }

    Bitmap save(Uri uri) throws IOException {
        Bitmap bitmap = Build.VERSION.SDK_INT >= 28 ? decodeModern(uri) : decodeLegacy(uri);
        if (bitmap == null) throw new IOException("Unsupported photo");
        int size = Math.min(bitmap.getWidth(), bitmap.getHeight());
        Bitmap square = Bitmap.createBitmap(bitmap, (bitmap.getWidth() - size) / 2,
                (bitmap.getHeight() - size) / 2, size, size);
        if (size > 512) square = Bitmap.createScaledBitmap(square, 512, 512, true);
        FileOutputStream output = file.startWrite();
        try {
            if (!square.compress(Bitmap.CompressFormat.JPEG, 90, output)) {
                throw new IOException("Could not write photo");
            }
            file.finishWrite(output);
            return square;
        } catch (IOException | RuntimeException error) {
            file.failWrite(output);
            throw error;
        }
    }

    void remove() {
        file.delete();
    }

    @android.annotation.TargetApi(28)
    private Bitmap decodeModern(Uri uri) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), uri),
                (decoder, info, source) -> {
                    int width = info.getSize().getWidth();
                    int height = info.getSize().getHeight();
                    float scale = Math.min(1f, 1024f / Math.max(width, height));
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
                });
    }

    private Bitmap decodeLegacy(Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("Photo unavailable");
            BitmapFactory.decodeStream(input, null, bounds);
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 1024) {
            options.inSampleSize *= 2;
        }
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(input, null, options);
        }
    }
}
