package com.pinhao.app;

import android.graphics.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class ImageExport {
  interface Progress {
    void update(String message);
  }

  static final class Candidate {
    final File file;
    final String mime;
    final int width, height;

    Candidate(File file, String mime, int width, int height) {
      this.file = file;
      this.mime = mime;
      this.width = width;
      this.height = height;
    }
  }

  static Candidate create(
      File folder,
      List<EditorState.Photo> photos,
      LayoutEngine.Plan plan,
      int paper,
      int quality,
      AtomicBoolean cancel,
      Progress progress)
      throws Exception {
    Bitmap output = null;
    File png = new File(folder, UUID.randomUUID() + ".png"),
        jpg = new File(folder, UUID.randomUUID() + ".jpg");
    boolean success = false;
    try {
      output = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888);
      Canvas canvas = new Canvas(output);
      canvas.drawColor(paper);
      Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
      for (int i = 0; i < photos.size(); i++) {
        check(cancel);
        EditorState.Photo photo = photos.get(i);
        LayoutEngine.Cell c = plan.cells.get(i);
        progress.update("正在拼接 " + (i + 1) + " / " + photos.size());
        Bitmap source =
            ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(new File(photo.path)),
                (d, info, src) -> {
                  double scale =
                      Math.min(1, Math.min(c.width() / photo.width, c.height() / photo.height));
                  d.setTargetSize(
                      Math.max(1, (int) Math.ceil(photo.width * scale)),
                      Math.max(1, (int) Math.ceil(photo.height * scale)));
                  d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
        try {
          float scale = Math.min(c.width() / source.getWidth(), c.height() / source.getHeight());
          float w = source.getWidth() * scale, h = source.getHeight() * scale;
          float l = c.left + (c.width() - w) / 2, t = c.top + (c.height() - h) / 2;
          canvas.drawBitmap(source, null, new RectF(l, t, l + w, t + h), paint);
        } finally {
          source.recycle();
        }
      }
      check(cancel);
      progress.update("正在计算实际文件大小…");
      if (quality == 2) {
        encode(output, png, true, 100);
        check(cancel);
        success = true;
        return new Candidate(png, "image/png", plan.width, plan.height);
      }
      encode(output, jpg, false, quality == 1 ? 78 : 94);
      check(cancel);
      if (quality == 0) {
        encode(output, png, true, 100);
        check(cancel);
        // Smart mode keeps PNG when JPEG creates visible errors at high-contrast edges.
        if (png.length() <= jpg.length() || !visuallyClose(output, jpg)) {
          jpg.delete();
          success = true;
          return new Candidate(png, "image/png", plan.width, plan.height);
        }
        png.delete();
      }
      success = true;
      return new Candidate(jpg, "image/jpeg", plan.width, plan.height);
    } finally {
      if (output != null) output.recycle();
      if (!success) {
        png.delete();
        jpg.delete();
      }
    }
  }

  private static boolean visuallyClose(Bitmap original, File jpeg) {
    Bitmap decoded = BitmapFactory.decodeFile(jpeg.getPath());
    if (decoded == null) return false;
    try {
      int step =
          Math.max(
              1, (int) Math.sqrt((long) original.getWidth() * original.getHeight() / 160000.0));
      double total = 0, edgeError = 0;
      int count = 0, edges = 0;
      for (int y = 0; y < original.getHeight(); y += step)
        for (int x = 0; x < original.getWidth(); x += step) {
          int a = original.getPixel(x, y), b = decoded.getPixel(x, y);
          double error =
              (Math.abs(Color.red(a) - Color.red(b))
                      + Math.abs(Color.green(a) - Color.green(b))
                      + Math.abs(Color.blue(a) - Color.blue(b)))
                  / 3.0;
          total += error;
          count++;
          int next = original.getPixel(Math.min(x + 1, original.getWidth() - 1), y);
          if (Math.abs(Color.red(a) - Color.red(next))
                  + Math.abs(Color.green(a) - Color.green(next))
                  + Math.abs(Color.blue(a) - Color.blue(next))
              > 100) {
            edgeError += error;
            edges++;
          }
        }
      return total / Math.max(1, count) < 3.5 && edgeError / Math.max(1, edges) < 2.5;
    } finally {
      decoded.recycle();
    }
  }

  private static void encode(Bitmap bitmap, File file, boolean png, int quality)
      throws IOException {
    try (OutputStream stream = new FileOutputStream(file)) {
      if (!bitmap.compress(
          png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, quality, stream))
        throw new IOException("图片编码失败");
    }
  }

  static void check(AtomicBoolean cancel) throws IOException {
    if (cancel.get() || Thread.currentThread().isInterrupted()) throw new IOException("已取消");
  }
}
