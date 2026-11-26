package com.pinhao.app;

import android.content.Context;
import android.graphics.*;
import android.util.LruCache;
import android.view.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

/** Decode the visible part at the screen's resolution, including after a zoom. */
final class SharpPreview extends View {
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final ExecutorService decoder = Executors.newSingleThreadExecutor();
  private final LruCache<String, Bitmap> cache =
      new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
          return value.getAllocationByteCount();
        }
      };
  private final Set<String> pending = new HashSet<>();
  private final Set<String> failed = new HashSet<>();
  private List<EditorState.Photo> photos = Collections.emptyList();
  private LayoutEngine.Plan plan;
  private int paper = -1;
  private float zoom = 1, offsetX, offsetY, lastX, lastY, fit = 1;
  private final ScaleGestureDetector scaler;
  private final GestureDetector gestures;
  private boolean disposed;

  SharpPreview(Context context) {
    super(context);
    setContentDescription("高清拼图预览，双指缩放，拖动查看，双击复位");
    scaler =
        new ScaleGestureDetector(
            context,
            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
              @Override
              public boolean onScale(ScaleGestureDetector detector) {
                float previous = zoom;
                zoom = Math.max(1, Math.min(40, zoom * detector.getScaleFactor()));
                float x = detector.getFocusX() - getWidth() / 2f,
                    y = detector.getFocusY() - getHeight() / 2f;
                offsetX = x - (x - offsetX) * zoom / previous;
                offsetY = y - (y - offsetY) * zoom / previous;
                constrain();
                invalidate();
                return true;
              }
            });
    gestures =
        new GestureDetector(
            context,
            new GestureDetector.SimpleOnGestureListener() {
              @Override
              public boolean onDown(MotionEvent event) {
                return true;
              }

              @Override
              public boolean onDoubleTap(MotionEvent event) {
                reset();
                return true;
              }

              @Override
              public boolean onSingleTapUp(MotionEvent event) {
                performClick();
                return true;
              }
            });
  }

  void show(List<EditorState.Photo> values, LayoutEngine.Plan layout, int background) {
    photos = new ArrayList<>(values);
    plan = layout;
    paper = background;
    reset();
  }

  void showFile(File file) {
    decoder.execute(
        () -> {
          try {
            int[] dimensions = new int[2];
            Bitmap bitmap =
                ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(file),
                    (d, info, src) -> {
                      dimensions[0] = info.getSize().getWidth();
                      dimensions[1] = info.getSize().getHeight();
                      d.setTargetSize(1, 1);
                      d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
            bitmap.recycle();
            EditorState.Photo p =
                new EditorState.Photo(file.getPath(), file.getName(), dimensions[0], dimensions[1]);
            LayoutEngine.Plan layout =
                LayoutEngine.plan(
                    Collections.singletonList(new LayoutEngine.Size(p.width, p.height)),
                    0,
                    p.width,
                    0,
                    1,
                    Long.MAX_VALUE,
                    Integer.MAX_VALUE);
            post(
                () -> {
                  if (!disposed) show(Collections.singletonList(p), layout, -1);
                });
          } catch (Exception e) {
            post(
                () -> {
                  setContentDescription("图片暂时无法读取");
                  invalidate();
                });
          }
        });
  }

  void reset() {
    zoom = 1;
    offsetX = offsetY = 0;
    invalidate();
  }

  private void constrain() {
    if (plan == null) return;
    float x = Math.max(0, (plan.width * fit * zoom - getWidth()) / 2f + 12);
    float y = Math.max(0, (plan.height * fit * zoom - getHeight()) / 2f + 12);
    offsetX = Math.max(-x, Math.min(x, offsetX));
    offsetY = Math.max(-y, Math.min(y, offsetY));
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    canvas.drawColor(0xffeeefe9);
    if (plan == null) {
      paint.setColor(0xff798277);
      paint.setTextAlign(Paint.Align.CENTER);
      paint.setTextSize(16 * getResources().getDisplayMetrics().scaledDensity);
      canvas.drawText("添加照片，开始拼图", getWidth() / 2f, getHeight() / 2f, paint);
      return;
    }
    fit = Math.min((getWidth() - 24f) / plan.width, (getHeight() - 24f) / plan.height);
    float scale = fit * zoom;
    float originX = (getWidth() - plan.width * scale) / 2f + offsetX;
    float originY = (getHeight() - plan.height * scale) / 2f + offsetY;
    paint.setColor(paper);
    canvas.drawRect(
        originX, originY, originX + plan.width * scale, originY + plan.height * scale, paint);
    for (int i = 0; i < photos.size(); i++) {
      EditorState.Photo photo = photos.get(i);
      LayoutEngine.Cell cell = plan.cells.get(i);
      float ratio = Math.min(cell.width() / photo.width, cell.height() / photo.height);
      float left = originX + (cell.left + (cell.width() - photo.width * ratio) / 2) * scale;
      float top = originY + (cell.top + (cell.height() - photo.height * ratio) / 2) * scale;
      float w = photo.width * ratio * scale, h = photo.height * ratio * scale;
      RectF visible = new RectF(left, top, left + w, top + h);
      if (!visible.intersect(0, 0, getWidth(), getHeight())) continue;
      // ImageDecoder applies EXIF orientation before target scaling and cropping.
      double sample = Math.min(1, Math.max(w / photo.width, h / photo.height));
      int tw = Math.max(1, (int) Math.ceil(photo.width * sample)),
          th = Math.max(1, (int) Math.ceil(photo.height * sample));
      int l = Math.max(0, (int) Math.floor((visible.left - left) / w * tw));
      int t = Math.max(0, (int) Math.floor((visible.top - top) / h * th));
      int r = Math.min(tw, Math.max(l + 1, (int) Math.ceil((visible.right - left) / w * tw)));
      int b = Math.min(th, Math.max(t + 1, (int) Math.ceil((visible.bottom - top) / h * th)));
      Rect crop = new Rect(l, t, r, b);
      RectF destination =
          new RectF(left + l * w / tw, top + t * h / th, left + r * w / tw, top + b * h / th);
      String key = photo.path + ":" + tw + ":" + th + ":" + crop.toShortString();
      Bitmap tile = cache.get(key);
      if (tile != null) canvas.drawBitmap(tile, null, destination, paint);
      else request(photo, tw, th, crop, key);
    }
  }

  private void request(EditorState.Photo photo, int width, int height, Rect crop, String key) {
    if (disposed || pending.contains(key) || failed.contains(key) || pending.size() > 8) return;
    pending.add(key);
    decoder.execute(
        () -> {
          Bitmap tile = null;
          try {
            tile =
                ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(new File(photo.path)),
                    (d, info, src) -> {
                      d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                      d.setTargetSize(width, height);
                      d.setCrop(crop);
                    });
          } catch (Exception | OutOfMemoryError ignored) {
          }
          final Bitmap result = tile;
          post(
              () -> {
                pending.remove(key);
                if (disposed) {
                  if (result != null) result.recycle();
                  return;
                }
                if (result != null) cache.put(key, result);
                else failed.add(key);
                invalidate();
              });
        });
  }

  @Override
  public boolean onTouchEvent(MotionEvent event) {
    if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN || zoom > 1)
      getParent().requestDisallowInterceptTouchEvent(true);
    scaler.onTouchEvent(event);
    gestures.onTouchEvent(event);
    if (event.getActionMasked() == MotionEvent.ACTION_MOVE
        && !scaler.isInProgress()
        && event.getPointerCount() == 1
        && zoom > 1) {
      offsetX += event.getX() - lastX;
      offsetY += event.getY() - lastY;
      constrain();
      invalidate();
    }
    lastX = event.getX();
    lastY = event.getY();
    if (event.getActionMasked() == MotionEvent.ACTION_UP
        || event.getActionMasked() == MotionEvent.ACTION_CANCEL)
      getParent().requestDisallowInterceptTouchEvent(false);
    return true;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }

  void dispose() {
    disposed = true;
    decoder.shutdownNow();
    cache.evictAll();
  }
}
