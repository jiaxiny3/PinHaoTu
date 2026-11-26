package com.pinhao.app;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
  static final int BG = 0xfffaf9f6,
      INK = 0xff232f28,
      GREEN = 0xff285b47,
      MUTED = 0xff737d73,
      LINE = 0xffe2e6dd;
  EditorState state;
  DraftStore store;
  Updater updater;
  SharpPreview preview;
  final Handler ui = new Handler(Looper.getMainLooper());
  final ExecutorService worker = Executors.newSingleThreadExecutor();
  final ArrayDeque<Intent> shares = new ArrayDeque<>();
  final List<SharpPreview> extraPreviews = new ArrayList<>();
  LinearLayout root, photoHost, toolbar, content;
  HorizontalScrollView horizontal;
  ScrollView gridScroll;
  TextView count,
      status,
      summary,
      addButton,
      exportButton,
      undoButton,
      redoButton,
      multiButton,
      expandButton;
  TextView gapButton, widthButton, paperButton;
  final TextView[] tabs = new TextView[3];
  boolean busy, closed;
  AtomicBoolean cancellation;

  @Override
  public void onCreate(Bundle bundle) {
    super.onCreate(bundle);
    store = new DraftStore(this);
    Object retained = getLastNonConfigurationInstance();
    try {
      state = retained instanceof EditorState ? (EditorState) retained : store.load();
      store.clean(state.referencedPaths());
      if (retained == null) {
        File[] cached = getCacheDir().listFiles();
        if (cached != null) {
          for (File file : cached) {
            if (file.getName().matches("[0-9a-f-]{36}\\.(png|jpg)")) file.delete();
          }
        }
      }
    } catch (Exception e) {
      state = new EditorState();
      toast("草稿无法读取，已新建拼图");
    }
    buildUi();
    updater = new Updater(this);
    refresh();
    if (bundle == null) receive(getIntent());
    ui.postDelayed(
        () -> {
          if (!closed && !busy) updater.autoCheck();
        },
        2000);
  }

  @Override
  public Object onRetainNonConfigurationInstance() {
    return state;
  }

  @Override
  public void onConfigurationChanged(android.content.res.Configuration config) {
    super.onConfigurationChanged(config);
    refreshPhotos();
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    receive(intent);
  }

  void receive(Intent intent) {
    if (intent != null
        && (Intent.ACTION_SEND.equals(intent.getAction())
            || Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction()))) shares.add(intent);
    nextShare();
  }

  void nextShare() {
    if (busy || closed || shares.isEmpty()) return;
    Intent intent = shares.remove();
    ArrayList<Uri> values = new ArrayList<>();
    if (intent.getType() != null && intent.getType().startsWith("image/")) {
      if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
        ArrayList<Uri> list = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        if (list != null) values.addAll(list);
      } else {
        Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri != null) values.add(uri);
      }
      if (values.isEmpty() && intent.getClipData() != null)
        for (int i = 0; i < intent.getClipData().getItemCount(); i++) {
          Uri uri = intent.getClipData().getItemAt(i).getUri();
          if (uri != null) values.add(uri);
        }
    }
    if (values.isEmpty()) {
      message("未收到图片", "请从来源应用的看图页面分享图片文件。当前分享可能只有文字或链接。");
      return;
    }
    importPhotos(values, true);
  }

  void buildUi() {
    getWindow().setStatusBarColor(BG);
    getWindow().setNavigationBarColor(BG);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    root = column();
    root.setBackgroundColor(BG);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              dp(16) + i.getSystemWindowInsetLeft(),
              i.getSystemWindowInsetTop(),
              dp(16) + i.getSystemWindowInsetRight(),
              i.getSystemWindowInsetBottom());
          return i;
        });
    setContentView(root);
    LinearLayout header = row();
    header.setPadding(0, dp(12), 0, dp(10));
    header.addView(text("拼好图", 25, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
    TextView about = button("关于", false);
    header.addView(about, new LinearLayout.LayoutParams(dp(60), dp(40)));
    about.setOnClickListener(v -> about());
    root.addView(header);
    ScrollView editor = new ScrollView(this);
    editor.setFillViewport(true);
    editor.setVerticalScrollBarEnabled(false);
    content = column();
    editor.addView(content);
    root.addView(editor, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout previewHead = row();
    summary = text("", 11, MUTED, false);
    previewHead.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));
    TextView full = button("全屏", false);
    previewHead.addView(full, new LinearLayout.LayoutParams(dp(60), dp(36)));
    full.setOnClickListener(
        v -> {
          if (!state.photos.isEmpty()) viewImage(null, null);
        });
    content.addView(previewHead);
    preview = new SharpPreview(this);
    preview.setBackground(shape(0xffeeefe9, 18, 0));
    preview.setClipToOutline(true);
    LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, dp(160), 1);
    pp.topMargin = dp(8);
    pp.bottomMargin = dp(10);
    content.addView(preview, pp);
    LinearLayout modes = row();
    String[] names = {"纵向", "横向", "网格"};
    for (int i = 0; i < 3; i++) {
      int value = i;
      tabs[i] = button(names[i], false);
      modes.addView(tabs[i], new LinearLayout.LayoutParams(0, dp(42), 1));
      tabs[i].setOnClickListener(
          v -> {
            if (!busy && state.mode != value) change(() -> state.mode = value);
          });
    }
    content.addView(modes);
    space(content, 6);
    LinearLayout options = row();
    gapButton = button("", false);
    paperButton = button("", false);
    widthButton = button("", false);
    for (TextView b : new TextView[] {gapButton, paperButton, widthButton}) {
      b.setTextSize(11);
      options.addView(b, new LinearLayout.LayoutParams(0, dp(38), 1));
    }
    gapButton.setOnClickListener(v -> chooseGap());
    paperButton.setOnClickListener(v -> choosePaper());
    widthButton.setOnClickListener(v -> chooseWidth());
    content.addView(options);
    TextView handle = text("━━", 16, MUTED, true);
    handle.setGravity(Gravity.CENTER);
    handle.setContentDescription("点击展开，拖动调整排序区高度");
    content.addView(handle, new LinearLayout.LayoutParams(-1, dp(28)));
    handle.setOnTouchListener(
        new View.OnTouchListener() {
          float start;
          int height;
          boolean moved;

          public boolean onTouch(View v, MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
              start = e.getRawY();
              height = state.expanded ? state.panelHeight : 86;
              moved = false;
              v.getParent().requestDisallowInterceptTouchEvent(true);
              return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
              int delta =
                  (int) ((start - e.getRawY()) / getResources().getDisplayMetrics().density);
              if (Math.abs(delta) > 8) {
                moved = true;
                state.expanded = true;
                state.panelHeight = Math.max(140, Math.min(400, height + delta));
                photoHost.getLayoutParams().height = dp(state.panelHeight);
                photoHost.requestLayout();
              }
              return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
              v.getParent().requestDisallowInterceptTouchEvent(false);
              if (!moved) state.expanded = !state.expanded;
              refreshPhotos();
              persist();
              return true;
            }
            return true;
          }
        });
    LinearLayout photoHead = row();
    count = text("", 12, INK, true);
    photoHead.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
    multiButton = button("多选", false);
    expandButton = button("展开", false);
    photoHead.addView(multiButton, new LinearLayout.LayoutParams(dp(60), dp(36)));
    photoHead.addView(expandButton, new LinearLayout.LayoutParams(dp(60), dp(36)));
    multiButton.setOnClickListener(
        v -> {
          if (!busy) {
            state.multiple = !state.multiple;
            if (!state.multiple) state.selected.clear();
            refreshPhotos();
          }
        });
    expandButton.setOnClickListener(
        v -> {
          state.expanded = !state.expanded;
          refreshPhotos();
          persist();
        });
    content.addView(photoHead);
    toolbar = row();
    content.addView(toolbar);
    photoHost = column();
    content.addView(photoHost, new LinearLayout.LayoutParams(-1, dp(86)));
    LinearLayout history = row();
    undoButton = button("撤销", false);
    redoButton = button("重做", false);
    TextView reverse = button("逆序", false), clear = button("清空", false);
    for (TextView b : new TextView[] {undoButton, redoButton, reverse, clear})
      history.addView(b, new LinearLayout.LayoutParams(0, dp(40), 1));
    root.addView(history);
    undoButton.setOnClickListener(
        v -> {
          if (!busy) {
            state.undo();
            refresh();
          }
        });
    redoButton.setOnClickListener(
        v -> {
          if (!busy) {
            state.redo();
            refresh();
          }
        });
    reverse.setOnClickListener(
        v -> {
          if (!busy && state.photos.size() > 1) change(() -> Collections.reverse(state.photos));
        });
    clear.setOnClickListener(
        v -> {
          if (!busy && !state.photos.isEmpty()) {
            Set<String> all = new HashSet<>();
            for (EditorState.Photo p : state.photos) all.add(p.path);
            state.remove(all);
            refresh();
            notice("已清空，可撤销");
          }
        });
    status = text("", 11, GREEN, false);
    status.setGravity(Gravity.CENTER);
    root.addView(status, new LinearLayout.LayoutParams(-1, dp(27)));
    LinearLayout actions = row();
    addButton = button("＋ 添加照片", false);
    exportButton = button("导出图片", true);
    actions.addView(addButton, new LinearLayout.LayoutParams(0, dp(50), 1));
    LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(0, dp(50), 1.3f);
    ep.leftMargin = dp(8);
    actions.addView(exportButton, ep);
    actions.setPadding(0, 0, 0, dp(10));
    root.addView(actions);
    addButton.setOnClickListener(v -> pick());
    exportButton.setOnClickListener(v -> exportOptions());
  }

  void change(Runnable operation) {
    if (busy) return;
    state.checkpoint();
    operation.run();
    refresh();
  }

  void persist() {
    try {
      store.save(state);
    } catch (Exception e) {
      notice("草稿保存失败，请检查存储空间");
    }
  }

  void refresh() {
    persist();
    refreshPhotos();
    for (int i = 0; i < 3; i++)
      tabs[i].setBackground(shape(i == state.mode ? 0xffdce9d4 : -1, 12, LINE));
    gapButton.setText("间距 " + state.gap);
    paperButton.setText(state.mode == 2 ? "网格 " + state.columns + " 列" : "底色");
    widthButton.setText("宽度 " + (state.width == 0 ? "原宽" : state.width));
    LayoutEngine.Plan plan = null;
    try {
      if (!state.photos.isEmpty()) plan = plan();
    } catch (Exception e) {
      notice(e.getMessage());
    }
    summary.setText(
        plan == null
            ? "添加照片后预览"
            : plan.width + " × " + plan.height + (plan.reduced ? " · 尺寸已适配" : " px"));
    preview.show(state.photos, plan, state.paper);
    setBusy(busy);
  }

  LayoutEngine.Plan plan() {
    return state.plan();
  }

  void setBusy(boolean value) {
    busy = value;
    addButton.setEnabled(!value);
    exportButton.setEnabled(!value && !state.photos.isEmpty());
    undoButton.setEnabled(!value && state.canUndo());
    redoButton.setEnabled(!value && state.canRedo());
  }

  void notice(String value) {
    status.setText(value);
  }

  void refreshPhotos() {
    if (photoHost == null) return;
    int oldX = horizontal == null ? 0 : horizontal.getScrollX(),
        oldY = gridScroll == null ? 0 : gridScroll.getScrollY();
    count.setText(
        state.multiple
            ? "已选 " + state.selected.size() + " / " + state.photos.size()
            : "照片 " + state.photos.size());
    multiButton.setText(state.multiple ? "完成" : "多选");
    expandButton.setText(state.expanded ? "折叠" : "展开");
    toolbar.removeAllViews();
    if (state.multiple) {
      TextView all = button("全选", false),
          none = button("取消选择", false),
          remove = button("删除所选", false);
      for (TextView b : new TextView[] {all, none, remove})
        toolbar.addView(b, new LinearLayout.LayoutParams(0, dp(36), 1));
      all.setOnClickListener(
          v -> {
            if (!busy) {
              for (EditorState.Photo p : state.photos) state.selected.add(p.path);
              refreshPhotos();
            }
          });
      none.setOnClickListener(
          v -> {
            state.selected.clear();
            refreshPhotos();
          });
      remove.setOnClickListener(
          v -> {
            if (!busy) {
              state.remove(new HashSet<>(state.selected));
              refresh();
              notice("已删除所选，可撤销");
            }
          });
    }
    photoHost.removeAllViews();
    photoHost.getLayoutParams().height = dp(state.expanded ? state.panelHeight : 86);
    LinearLayout container = state.expanded ? column() : row();
    int tile =
        state.expanded
            ? Math.max(dp(80), (getResources().getDisplayMetrics().widthPixels - dp(52)) / 3)
            : dp(76);
    if (state.expanded) {
      gridScroll = new ScrollView(this);
      gridScroll.addView(container);
      photoHost.addView(gridScroll);
    } else {
      horizontal = new HorizontalScrollView(this);
      horizontal.addView(container);
      horizontal.setHorizontalScrollBarEnabled(false);
      photoHost.addView(horizontal);
    }
    LinearLayout line = container;
    for (int i = 0; i < state.photos.size(); i++) {
      if (state.expanded && i % 3 == 0) {
        line = row();
        container.addView(line);
      }
      EditorState.Photo photo = state.photos.get(i);
      int index = i;
      FrameLayout frame = new FrameLayout(this);
      frame.setBackground(shape(state.selected.contains(photo.path) ? 0xffbdd2b7 : -1, 12, LINE));
      frame.setClipToOutline(true);
      frame.setPadding(dp(3), dp(3), dp(3), dp(3));
      ImageView image = new ImageView(this);
      image.setScaleType(ImageView.ScaleType.FIT_CENTER);
      frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
      loadThumb(photo, image);
      TextView number = text(" " + (i + 1) + " ", 11, -1, true);
      number.setBackground(shape(0xb3232f28, 6, 0));
      FrameLayout.LayoutParams np =
          new FrameLayout.LayoutParams(-2, dp(22), Gravity.TOP | Gravity.LEFT);
      np.setMargins(dp(3), dp(3), 0, 0);
      frame.addView(number, np);
      TextView cross =
          text(
              state.multiple ? (state.selected.contains(photo.path) ? "✓" : "○") : "×",
              18,
              GREEN,
              true);
      cross.setGravity(Gravity.CENTER);
      cross.setBackground(shape(0xeeffffff, 18, 0));
      cross.setContentDescription((state.multiple ? "选择第 " : "移除第 ") + (i + 1) + " 张");
      frame.addView(
          cross, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP | Gravity.RIGHT));
      cross.setOnClickListener(
          v -> {
            if (busy) return;
            if (state.multiple) select(photo);
            else {
              state.remove(Collections.singleton(photo.path));
              refresh();
              notice("已移除，可撤销");
            }
          });
      frame.setContentDescription("第 " + (i + 1) + " 张照片，长按拖动");
      frame.setOnClickListener(
          v -> {
            if (busy) return;
            if (state.multiple) select(photo);
            else photoPanel(photo);
          });
      frame.setOnLongClickListener(
          v -> {
            if (busy) return false;
            Set<String> moving = new HashSet<>();
            if (state.multiple && state.selected.contains(photo.path))
              moving.addAll(state.selected);
            else moving.add(photo.path);
            notice("正在移动 " + moving.size() + " 张");
            v.startDragAndDrop(
                ClipData.newPlainText("photos", ""), new View.DragShadowBuilder(v), moving, 0);
            return true;
          });
      frame.setOnDragListener(
          (v, e) -> {
            if (busy) return false;
            if (e.getAction() == DragEvent.ACTION_DRAG_STARTED)
              return e.getLocalState() instanceof Set;
            if (e.getAction() == DragEvent.ACTION_DRAG_LOCATION) {
              v.setBackground(shape(0xffdce9d4, 12, GREEN));
              notice("插入到第 " + (index + 1) + " 张" + (e.getX() > v.getWidth() / 2 ? "之后" : "之前"));
              autoScroll(v, e);
              return true;
            }
            if (e.getAction() == DragEvent.ACTION_DROP) {
              @SuppressWarnings("unchecked")
              Set<String> moving = (Set<String>) e.getLocalState();
              state.move(moving, index + (e.getX() > v.getWidth() / 2 ? 1 : 0));
              refresh();
              return true;
            }
            if (e.getAction() == DragEvent.ACTION_DRAG_EXITED
                || e.getAction() == DragEvent.ACTION_DRAG_ENDED) {
              v.setBackground(
                  shape(state.selected.contains(photo.path) ? 0xffbdd2b7 : -1, 12, LINE));
              return true;
            }
            return true;
          });
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(tile, state.expanded ? dp(132) : dp(78));
      lp.setMargins(0, dp(4), dp(6), dp(4));
      line.addView(frame, lp);
    }
    if (state.photos.isEmpty()) {
      TextView empty = text("添加照片或从其他应用分享图片", 12, MUTED, false);
      empty.setGravity(Gravity.CENTER);
      container.addView(empty, new LinearLayout.LayoutParams(-1, dp(72)));
    }
    if (state.expanded) gridScroll.post(() -> gridScroll.scrollTo(0, oldY));
    else horizontal.post(() -> horizontal.scrollTo(oldX, 0));
  }

  void autoScroll(View tile, DragEvent event) {
    int[] p = new int[2], h = new int[2];
    tile.getLocationOnScreen(p);
    photoHost.getLocationOnScreen(h);
    float x = p[0] + event.getX() - h[0], y = p[1] + event.getY() - h[1];
    if (state.expanded) {
      if (y < dp(40)) gridScroll.smoothScrollBy(0, -dp(28));
      else if (y > photoHost.getHeight() - dp(40)) gridScroll.smoothScrollBy(0, dp(28));
    } else {
      if (x < dp(40)) horizontal.smoothScrollBy(-dp(28), 0);
      else if (x > photoHost.getWidth() - dp(40)) horizontal.smoothScrollBy(dp(28), 0);
    }
  }

  void select(EditorState.Photo photo) {
    if (!state.selected.add(photo.path)) state.selected.remove(photo.path);
    refreshPhotos();
  }

  final android.util.LruCache<String, Bitmap> thumbnails =
      new android.util.LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
          return b.getAllocationByteCount();
        }
      };

  void loadThumb(EditorState.Photo photo, ImageView image) {
    Bitmap cached = thumbnails.get(photo.path);
    if (cached != null) {
      image.setImageBitmap(cached);
      return;
    }
    worker.execute(
        () -> {
          try {
            Bitmap bitmap =
                ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(new File(photo.path)),
                    (d, info, src) -> {
                      double scale = Math.min(1, 400.0 / Math.max(photo.width, photo.height));
                      d.setTargetSize(
                          Math.max(1, (int) (photo.width * scale)),
                          Math.max(1, (int) (photo.height * scale)));
                      d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
            ui.post(
                () -> {
                  if (!closed) {
                    thumbnails.put(photo.path, bitmap);
                    image.setImageBitmap(bitmap);
                  }
                });
          } catch (Exception | OutOfMemoryError ignored) {
          }
        });
  }

  void photoPanel(EditorState.Photo photo) {
    Dialog dialog = new Dialog(this);
    LinearLayout panel = column();
    panel.setPadding(dp(20), dp(18), dp(20), dp(18));
    panel.setBackground(shape(BG, 20, 0));
    SharpPreview image = new SharpPreview(this);
    image.showFile(new File(photo.path));
    extraPreviews.add(image);
    panel.addView(image, new LinearLayout.LayoutParams(-1, dp(280)));
    TextView remove = button("移除这张照片", false), done = button("完成", true);
    remove.setTextColor(0xffa34338);
    panel.addView(remove, new LinearLayout.LayoutParams(-1, dp(48)));
    panel.addView(done, new LinearLayout.LayoutParams(-1, dp(48)));
    remove.setOnClickListener(
        v -> {
          if (!busy) {
            state.remove(Collections.singleton(photo.path));
            refresh();
            dialog.dismiss();
            notice("已移除，可撤销");
          }
        });
    done.setOnClickListener(v -> dialog.dismiss());
    dialog.setContentView(panel);
    dialog.setOnDismissListener(
        v -> {
          image.dispose();
          extraPreviews.remove(image);
        });
    dialog.show();
    dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
    dialog.getWindow().setGravity(Gravity.BOTTOM);
    dialog.getWindow().setLayout(-1, -2);
  }

  void viewImage(File file, Runnable after) {
    Dialog dialog = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar_Fullscreen);
    LinearLayout panel = column();
    panel.setBackgroundColor(BG);
    LinearLayout actions = row();
    TextView back = button("返回", false), reset = button("复位", false);
    actions.addView(back, new LinearLayout.LayoutParams(0, dp(50), 1));
    actions.addView(reset, new LinearLayout.LayoutParams(0, dp(50), 1));
    panel.addView(actions);
    SharpPreview image = new SharpPreview(this);
    extraPreviews.add(image);
    panel.addView(image, new LinearLayout.LayoutParams(-1, 0, 1));
    if (file != null) image.showFile(file);
    else
      try {
        image.show(state.photos, plan(), state.paper);
      } catch (Exception ignored) {
      }
    back.setOnClickListener(v -> dialog.dismiss());
    reset.setOnClickListener(v -> image.reset());
    dialog.setContentView(panel);
    dialog.setOnDismissListener(
        v -> {
          image.dispose();
          extraPreviews.remove(image);
          if (after != null && !closed) after.run();
        });
    dialog.show();
  }

  void chooseGap() {
    if (busy) return;
    int[] values = {0, 8, 16, 32};
    new AlertDialog.Builder(this)
        .setTitle("照片间距")
        .setItems(
            new String[] {"无间距", "8 像素", "16 像素", "32 像素"},
            (d, i) -> change(() -> state.gap = values[i]))
        .show();
  }

  void choosePaper() {
    if (busy) return;
    String[] labels =
        state.mode == 2
            ? new String[] {"纯白", "暖白", "深色", "2 列", "3 列"}
            : new String[] {"纯白", "暖白", "深色"};
    new AlertDialog.Builder(this)
        .setTitle("背景与网格")
        .setItems(
            labels,
            (d, i) ->
                change(
                    () -> {
                      if (i < 3) state.paper = new int[] {-1, BG, INK}[i];
                      else state.columns = i - 1;
                    }))
        .show();
  }

  void chooseWidth() {
    if (busy) return;
    int[] values = {1080, 1440, 2048, 0};
    new AlertDialog.Builder(this)
        .setTitle("输出总宽度")
        .setItems(
            new String[] {"1080 px", "1440 px", "2048 px", "按原图宽度"},
            (d, i) -> change(() -> state.width = values[i]))
        .show();
  }

  void pick() {
    if (busy) return;
    try {
      startActivityForResult(
          new Intent(Intent.ACTION_OPEN_DOCUMENT)
              .setType("image/*")
              .addCategory(Intent.CATEGORY_OPENABLE)
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          10);
    } catch (Exception e) {
      message("无法选图", "未找到可用的系统文件选择器");
    }
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != 10 || result != RESULT_OK || data == null) return;
    ArrayList<Uri> values = new ArrayList<>();
    if (data.getClipData() != null)
      for (int i = 0; i < data.getClipData().getItemCount(); i++)
        values.add(data.getClipData().getItemAt(i).getUri());
    else if (data.getData() != null) values.add(data.getData());
    importPhotos(values, false);
  }

  void importPhotos(List<Uri> values, boolean shared) {
    int available = 30 - state.photos.size();
    if (available <= 0) {
      message("照片已满", "最多支持 30 张。请整理后重新添加或分享。");
      return;
    }
    List<Uri> pending = new ArrayList<>(values.subList(0, Math.min(available, values.size())));
    int excluded = values.size() - pending.size();
    setBusy(true);
    notice("正在读取照片…");
    worker.execute(
        () -> {
          List<EditorState.Photo> loaded = new ArrayList<>();
          int failures = 0;
          for (Uri uri : pending)
            try {
              loaded.add(store.importPhoto(uri));
            } catch (Exception | OutOfMemoryError e) {
              failures++;
            }
          int failed = failures;
          ui.post(
              () -> {
                if (closed) return;
                Set<String> digests = new HashSet<>();
                for (EditorState.Photo p : state.photos) digests.add(p.digest);
                int duplicates = 0;
                for (EditorState.Photo p : loaded) if (!digests.add(p.digest)) duplicates++;
                if (!loaded.isEmpty()) {
                  state.checkpoint();
                  state.photos.addAll(loaded);
                }
                setBusy(false);
                refresh();
                String detail = "已添加 " + loaded.size() + " 张，累计 " + state.photos.size() + " 张";
                if (duplicates > 0) detail += "。" + duplicates + " 张可能重复，已保留";
                if (failed > 0) detail += "。" + failed + " 张无法读取";
                if (excluded > 0) detail += "。达到上限，另有 " + excluded + " 张未添加，请整理后重试";
                notice(detail);
                if (shared)
                  new AlertDialog.Builder(this)
                      .setTitle("已收集图片")
                      .setMessage(detail)
                      .setNegativeButton("继续浏览", (d, w) -> moveTaskToBack(true))
                      .setPositiveButton("立即拼图", null)
                      .show();
                else if (duplicates + failed + excluded > 0) message("照片已处理", detail);
                nextShare();
              });
        });
  }

  void exportOptions() {
    if (busy || state.photos.isEmpty()) return;
    LayoutEngine.Plan layout;
    try {
      layout = plan();
    } catch (Exception e) {
      message("请调整排版", e.getMessage());
      return;
    }
    LinearLayout panel = column();
    panel.setPadding(dp(20), dp(8), dp(20), dp(8));
    panel.addView(
        text(
            layout.width
                + " × "
                + layout.height
                + " px"
                + (layout.reduced ? "\n尺寸已按内存和长边限制缩小" : ""),
            13,
            MUTED,
            false));
    RadioGroup modes = new RadioGroup(this);
    String[] labels = {"智能压缩 · 尽量保持观感", "省空间 · JPG", "无损保存 · PNG"};
    for (int i = 0; i < 3; i++) {
      RadioButton radio = new RadioButton(this);
      radio.setId(200 + i);
      radio.setText(labels[i]);
      modes.addView(radio);
    }
    modes.check(200 + state.quality);
    panel.addView(modes);
    new AlertDialog.Builder(this)
        .setTitle("导出设置")
        .setView(panel)
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "生成并查看大小",
            (d, w) -> {
              int quality = modes.getCheckedRadioButtonId() - 200;
              if (quality != state.quality) {
                state.checkpoint();
                state.quality = quality;
                persist();
              }
              prepareExport(layout);
            })
        .show();
  }

  void prepareExport(LayoutEngine.Plan plan) {
    List<EditorState.Photo> photos = new ArrayList<>(state.photos);
    int paper = state.paper, quality = state.quality;
    cancellation = new AtomicBoolean();
    AtomicBoolean cancelled = cancellation;
    setBusy(true);
    ProgressDialog progress = new ProgressDialog(this);
    progress.setTitle("生成导出预览");
    progress.setMessage("准备图片…");
    progress.setCancelable(false);
    progress.setButton(-2, "取消", (d, w) -> cancelled.set(true));
    progress.show();
    worker.execute(
        () -> {
          try {
            ImageExport.Candidate candidate =
                ImageExport.create(
                    getCacheDir(),
                    photos,
                    plan,
                    paper,
                    quality,
                    cancelled,
                    value ->
                        ui.post(
                            () -> {
                              if (!closed) progress.setMessage(value);
                            }));
            ui.post(
                () -> {
                  progress.dismiss();
                  setBusy(false);
                  if (closed || cancelled.get()) {
                    candidate.file.delete();
                    return;
                  }
                  candidateDialog(candidate);
                  nextShare();
                });
          } catch (Exception | OutOfMemoryError e) {
            ui.post(
                () -> {
                  progress.dismiss();
                  setBusy(false);
                  if (!closed) {
                    if (!cancelled.get()) message("生成失败", "请降低输出宽度或减少照片，检查存储空间后重试。");
                    nextShare();
                  }
                });
          }
        });
  }

  void candidateDialog(ImageExport.Candidate candidate) {
    new AlertDialog.Builder(this)
        .setTitle("可以保存了")
        .setMessage(
            candidate.width
                + " × "
                + candidate.height
                + " px\n"
                + candidate.mime.replace("image/", "").toUpperCase(Locale.US)
                + " · "
                + android.text.format.Formatter.formatFileSize(this, candidate.file.length())
                + "（"
                + candidate.file.length()
                + " 字节）")
        .setNegativeButton("取消", (d, w) -> candidate.file.delete())
        .setNeutralButton(
            "查看实际效果", (d, w) -> viewImage(candidate.file, () -> candidateDialog(candidate)))
        .setPositiveButton("保存到相册", (d, w) -> saveCandidate(candidate))
        .setOnCancelListener(d -> candidate.file.delete())
        .show();
  }

  void saveCandidate(ImageExport.Candidate candidate) {
    setBusy(true);
    worker.execute(
        () -> {
          Uri uri = null;
          try {
            ContentValues values = new ContentValues();
            values.put(
                MediaStore.Images.Media.DISPLAY_NAME,
                "PinHaoTu_"
                    + System.currentTimeMillis()
                    + (candidate.mime.equals("image/png") ? ".png" : ".jpg"));
            values.put(MediaStore.Images.Media.MIME_TYPE, candidate.mime);
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Pinhao");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
            uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException();
            try (InputStream in = new FileInputStream(candidate.file);
                OutputStream out = getContentResolver().openOutputStream(uri)) {
              if (out == null) throw new IOException();
              byte[] bytes = new byte[65536];
              int n;
              while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
            }
            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            if (getContentResolver().update(uri, values, null, null) != 1) throw new IOException();
            Uri result = uri;
            candidate.file.delete();
            ui.post(
                () -> {
                  if (closed) return;
                  setBusy(false);
                  new AlertDialog.Builder(this)
                      .setTitle("已保存到相册")
                      .setMessage("Pictures / Pinhao")
                      .setNegativeButton("完成", null)
                      .setPositiveButton(
                          "分享",
                          (d, w) -> {
                            Intent share =
                                new Intent(Intent.ACTION_SEND)
                                    .setType(candidate.mime)
                                    .putExtra(Intent.EXTRA_STREAM, result)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            share.setClipData(ClipData.newRawUri("拼好图", result));
                            try {
                              startActivity(Intent.createChooser(share, "分享拼图"));
                            } catch (Exception e) {
                              toast("没有可用的分享应用");
                            }
                          })
                      .show();
                  nextShare();
                });
          } catch (Exception e) {
            if (uri != null)
              try {
                getContentResolver().delete(uri, null, null);
              } catch (Exception ignored) {
              }
            ui.post(
                () -> {
                  if (!closed) {
                    setBusy(false);
                    message("保存失败", "请检查存储空间后重试。");
                    candidateDialog(candidate);
                  }
                });
          }
        });
  }

  void about() {
    LinearLayout panel = column();
    panel.setPadding(dp(20), dp(8), dp(20), dp(8));
    panel.addView(text("拼好图 0.2.0\nCopyright 2026 jiaxiny3", 13, MUTED, false));
    TextView update = button("检查更新", true),
        github = button("项目与版本记录", false),
        license = button("MIT 许可证", false);
    for (TextView b : new TextView[] {update, github, license})
      panel.addView(b, new LinearLayout.LayoutParams(-1, dp(48)));
    update.setOnClickListener(v -> updater.check(true));
    github.setOnClickListener(
        v ->
            startActivity(
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/jiaxiny3/PinHaoTu"))));
    license.setOnClickListener(
        v -> {
          try (InputStream in = getAssets().open("LICENSE")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] bytes = new byte[4096];
            int n;
            while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
            message("MIT License", out.toString("UTF-8"));
          } catch (Exception e) {
            toast("许可证位于项目首页");
          }
        });
    Switch automatic = new Switch(this);
    automatic.setText("每天自动检查更新");
    automatic.setChecked(getPreferences(0).getBoolean("autoUpdate", true));
    automatic.setOnCheckedChangeListener(
        (b, on) -> getPreferences(0).edit().putBoolean("autoUpdate", on).apply());
    panel.addView(automatic);
    new AlertDialog.Builder(this)
        .setTitle("关于拼好图")
        .setView(panel)
        .setPositiveButton("完成", null)
        .show();
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (updater != null) updater.resumeInstall();
  }

  @Override
  protected void onPause() {
    super.onPause();
    persist();
  }

  @Override
  protected void onDestroy() {
    closed = true;
    if (cancellation != null) cancellation.set(true);
    preview.dispose();
    for (SharpPreview p : extraPreviews) p.dispose();
    if (updater != null) updater.close();
    worker.shutdown();
    if (!isChangingConfigurations() && !busy) store.clean(state.referencedPaths());
    super.onDestroy();
  }

  int dp(float value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  LinearLayout row() {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(LinearLayout.HORIZONTAL);
    v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  LinearLayout column() {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(LinearLayout.VERTICAL);
    return v;
  }

  TextView text(String value, int size, int color, boolean bold) {
    TextView v = new TextView(this);
    v.setText(value);
    v.setTextSize(size);
    v.setTextColor(color);
    v.setIncludeFontPadding(false);
    if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    return v;
  }

  GradientDrawable shape(int color, int radius, int stroke) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(radius));
    if (stroke != 0) g.setStroke(dp(1), stroke);
    return g;
  }

  RippleDrawable ripple(int color, int radius, int stroke) {
    return new RippleDrawable(
        ColorStateList.valueOf(0x18285B47),
        shape(color, radius, stroke),
        shape(Color.WHITE, radius, 0));
  }

  TextView button(String label, boolean primary) {
    TextView v = text(label, 14, primary ? Color.WHITE : GREEN, true);
    v.setGravity(Gravity.CENTER);
    v.setBackground(ripple(primary ? GREEN : Color.WHITE, 14, primary ? 0 : LINE));
    v.setClickable(true);
    v.setFocusable(true);
    v.setPadding(dp(6), dp(5), dp(6), dp(5));
    v.setMinHeight(dp(42));
    return v;
  }

  TextView smallButton(String label) {
    TextView v = button(label, false);
    v.setTextSize(11);
    v.setMinHeight(dp(38));
    return v;
  }

  void space(LinearLayout parent, int height) {
    View v = new View(this);
    parent.addView(v, new LinearLayout.LayoutParams(1, dp(height)));
  }

  void toast(String value) {
    Toast.makeText(this, value, Toast.LENGTH_SHORT).show();
  }

  void message(String title, String body) {
    if (!closed)
      new AlertDialog.Builder(this)
          .setTitle(title)
          .setMessage(body)
          .setPositiveButton("知道了", null)
          .show();
  }
}
