package com.pinhao.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    static final int BG = Color.rgb(250,249,246), INK = Color.rgb(35,47,40),
            MUTED = Color.rgb(119,127,119), GREEN = Color.rgb(40,91,71),
            LINE = Color.rgb(226,230,221), SOFT = Color.rgb(234,240,228);
    static final int PICK = 10, MAX_PHOTOS = 30;
    final ArrayList<Photo> photos = new ArrayList<>();
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final Handler ui = new Handler(Looper.getMainLooper());
    volatile int generation = 0;
    volatile boolean closed = false;
    int mode = 0, gap = 0, columns = 2, outputWidth = 1080, paper = Color.WHITE;
    boolean png = false, busy = false;
    LinearLayout root, strip, tabs;
    TextView countText, sizeText, exportButton, addButton, gapButton, widthButton, gridButton, formatText;
    TextView[] modeButtons = new TextView[3];
    PreviewView preview;
    LayoutEngine.Plan currentPlan;
    Uri lastExport;

    static class Photo {
        final Uri uri;
        final Bitmap thumb;
        final int width, height;
        Photo(Uri uri, Bitmap thumb, int width, int height) {
            this.uri=uri; this.thumb=thumb; this.width=width; this.height=height;
        }
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved != null) {
            mode=saved.getInt("mode"); gap=saved.getInt("gap"); columns=saved.getInt("columns",2);
            outputWidth=saved.getInt("width",1080); paper=saved.getInt("paper",Color.WHITE);
            png=saved.getBoolean("png");
            String exported = saved.getString("exported");
            if (exported != null) lastExport=Uri.parse(exported);
        }
        buildUi();
        if (saved != null) {
            ArrayList<String> paths=saved.getStringArrayList("photos");
            if (paths != null) {
                ArrayList<Uri> uris=new ArrayList<>();
                for (String path:paths) uris.add(Uri.parse(path));
                importPhotos(uris);
            }
        }
    }

    void buildUi() {
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,insets)-> {
            v.setPadding(dp(20)+insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    dp(20)+insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(root);
        LinearLayout header=row(); header.setPadding(0,dp(18),0,dp(17));
        LinearLayout brand=column();
        TextView title=text("拼好图",27,INK,true); brand.addView(title);
        TextView subtitle=text("几张照片，一张好图",12,MUTED,false); subtitle.setPadding(0,dp(3),0,0); brand.addView(subtitle);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView local=text("●  本机处理",11,GREEN,false); local.setPadding(dp(11),dp(7),dp(11),dp(7));
        local.setBackground(shape(SOFT,20,0)); header.addView(local); root.addView(header);

        ScrollView editorScroll=new ScrollView(this);
        editorScroll.setFillViewport(true); editorScroll.setVerticalScrollBarEnabled(false);
        LinearLayout content=column();
        editorScroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        root.addView(editorScroll,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout previewHead=row();
        TextView previewLabel=text("画布预览",12,MUTED,true);
        previewHead.addView(previewLabel,new LinearLayout.LayoutParams(0,-2,1));
        sizeText=text("等待添加照片",11,MUTED,false); previewHead.addView(sizeText);
        content.addView(previewHead); space(content,8);
        preview=new PreviewView(); preview.setBackground(shape(0xFFF0F0EA,20,0));
        preview.setClipToOutline(true);
        content.addView(preview,new LinearLayout.LayoutParams(-1,dp(180),1));
        TextView hint=text("双指缩放 · 放大后拖动查看 · 双击复位",10,MUTED,false);
        hint.setGravity(Gravity.CENTER); hint.setPadding(0,dp(7),0,dp(10)); content.addView(hint);

        tabs=row(); tabs.setPadding(dp(4),dp(4),dp(4),dp(4)); tabs.setBackground(shape(0xFFEEEFE9,14,0));
        String[] names={"纵向","横向","网格"};
        for (int i=0;i<3;i++) {
            final int index=i;
            TextView t=button(names[i],false); modeButtons[i]=t;
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(42),1);
            if (i>0) lp.leftMargin=dp(4);
            tabs.addView(t,lp);
            t.setOnClickListener(v->{if(!busy){mode=index; updateOptions(); schedulePreview();}});
        }
        content.addView(tabs); space(content,10);
        LinearLayout options=row();
        gapButton=smallButton(""); widthButton=smallButton(""); gridButton=smallButton("");
        options.addView(gapButton,new LinearLayout.LayoutParams(0,dp(38),1));
        LinearLayout.LayoutParams mid=new LinearLayout.LayoutParams(0,dp(38),1); mid.leftMargin=dp(7);
        options.addView(gridButton,mid);
        LinearLayout.LayoutParams end=new LinearLayout.LayoutParams(0,dp(38),1); end.leftMargin=dp(7);
        options.addView(widthButton,end); content.addView(options);
        gapButton.setOnClickListener(v->{if(!busy) chooseGap();});
        gridButton.setOnClickListener(v->{if(!busy) {if(mode==2) chooseColumns(); else choosePaper();}});
        widthButton.setOnClickListener(v->{if(!busy) chooseWidth();});
        space(content,16);

        LinearLayout photoHead=row();
        countText=text("照片  0",13,INK,true); photoHead.addView(countText,new LinearLayout.LayoutParams(0,-2,1));
        TextView orderHint=text("长按拖动排序 · 点击编辑",10,MUTED,false); photoHead.addView(orderHint);
        content.addView(photoHead); space(content,9);
        HorizontalScrollView photoScroll=new HorizontalScrollView(this);
        photoScroll.setHorizontalScrollBarEnabled(false);
        strip=row(); strip.setGravity(Gravity.CENTER_VERTICAL); photoScroll.addView(strip);
        content.addView(photoScroll,new LinearLayout.LayoutParams(-1,dp(78)));
        space(root,14);

        LinearLayout actions=row();
        addButton=button("＋ 添加照片",false);
        actions.addView(addButton,new LinearLayout.LayoutParams(0,dp(52),1));
        exportButton=button("导出图片",true);
        LinearLayout.LayoutParams exportLp=new LinearLayout.LayoutParams(0,dp(52),1.45f); exportLp.leftMargin=dp(10);
        actions.addView(exportButton,exportLp); root.addView(actions);
        addButton.setOnClickListener(v->pickPhotos()); exportButton.setOnClickListener(v->exportOptions());
        formatText=text("离线拼接 · 无水印",10,MUTED,false); formatText.setGravity(Gravity.CENTER);
        formatText.setPadding(0,dp(10),0,dp(12)); root.addView(formatText);
        updateOptions(); refreshStrip();
    }

    void updateOptions() {
        for(int i=0;i<3;i++) {
            modeButtons[i].setBackground(ripple(i==mode?Color.WHITE:0x00FFFFFF,11,0));
            modeButtons[i].setTextColor(i==mode?GREEN:MUTED); modeButtons[i].setSelected(i==mode);
        }
        gapButton.setText(gap==0?"间距  无":"间距  "+gap);
        gridButton.setText(mode==2?"网格  "+columns+" 列":"底色  "+(paper==Color.WHITE?"白":paper==BG?"暖白":"深色"));
        widthButton.setText("宽度  "+outputWidth);
    }
    void setBusy(boolean value,String message) {
        busy=value; addButton.setEnabled(!value); exportButton.setEnabled(!value&&!photos.isEmpty());
        addButton.setAlpha(value?.45f:1); exportButton.setAlpha(value||photos.isEmpty()?.45f:1);
        exportButton.setText(value?message:"导出图片");
    }
    void pickPhotos() {
        if(busy)return;
        if(photos.size()>=MAX_PHOTOS){toast("第一版最多拼接 30 张照片");return;}
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {startActivityForResult(intent,PICK);} catch(Exception ex){message("无法打开选图器","请确认手机上有可用的文件或照片选择器。");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=PICK||result!=RESULT_OK||data==null)return;
        ArrayList<Uri> selected=new ArrayList<>();
        ClipData clip=data.getClipData();
        if(clip!=null)for(int i=0;i<clip.getItemCount();i++) selected.add(clip.getItemAt(i).getUri());
        else if(data.getData()!=null)selected.add(data.getData());
        int granted=data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION;
        for(Uri uri:selected)try{getContentResolver().takePersistableUriPermission(uri,granted);}catch(Exception ignored){}
        importPhotos(selected);
    }
    void importPhotos(List<Uri> uris) {
        if(uris.isEmpty())return;
        int available=MAX_PHOTOS-photos.size();
        ArrayList<Uri> pending=new ArrayList<>(uris.subList(0,Math.min(available,uris.size())));
        if(pending.size()<uris.size())toast("已保留前 "+pending.size()+" 张，最多支持 30 张");
        setBusy(true,"正在读取…");
        worker.execute(()-> {
            ArrayList<Photo> loaded=new ArrayList<>(); int failures=0;
            for(Uri uri:pending) {
                if(closed)return;
                try {
                    int[] dimensions=new int[2];
                    Bitmap thumb=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(decoder,info,src)-> {
                        dimensions[0]=info.getSize().getWidth(); dimensions[1]=info.getSize().getHeight();
                        double scale=Math.min(1,320.0/Math.max(dimensions[0],dimensions[1]));
                        decoder.setTargetSize(Math.max(1,(int)(dimensions[0]*scale)),Math.max(1,(int)(dimensions[1]*scale)));
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
                    loaded.add(new Photo(uri,thumb,dimensions[0],dimensions[1]));
                } catch(Exception|OutOfMemoryError error){failures++;}
            }
            final int skipped=failures;
            ui.post(()-> {
                if(closed)return;
                photos.addAll(loaded); setBusy(false,""); refreshStrip(); schedulePreview();
                if(skipped>0)message("部分照片未能读取",skipped+" 张照片可能已失效、尚未下载到本机，或格式不受支持。其他照片已添加。");
            });
        });
    }
    void refreshStrip() {
        strip.removeAllViews(); countText.setText("照片  "+photos.size());
        if(photos.isEmpty()) {
            TextView empty=text("添加照片后，在这里调整顺序",12,MUTED,false);
            empty.setGravity(Gravity.CENTER); empty.setBackground(shape(0xFFF0F0EA,12,0));
            strip.addView(empty,new LinearLayout.LayoutParams(dp(280),dp(72)));
            empty.setOnClickListener(v->pickPhotos());
        }
        for(int i=0;i<photos.size();i++) {
            final Photo photo=photos.get(i);
            FrameLayout tile=new FrameLayout(this); tile.setBackground(shape(Color.WHITE,12,LINE));
            tile.setClipToOutline(true);
            ImageView image=new ImageView(this); image.setScaleType(ImageView.ScaleType.CENTER_CROP); image.setImageBitmap(photo.thumb);
            tile.addView(image,new FrameLayout.LayoutParams(-1,-1));
            TextView number=text(String.valueOf(i+1),11,Color.WHITE,true);
            number.setGravity(Gravity.CENTER); number.setBackground(shape(0xB3232F28,7,0));
            FrameLayout.LayoutParams badge=new FrameLayout.LayoutParams(dp(23),dp(23),Gravity.TOP|Gravity.LEFT);
            badge.setMargins(dp(4),dp(4),0,0); tile.addView(number,badge);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(70),dp(72)); lp.rightMargin=dp(8);
            strip.addView(tile,lp);
            tile.setContentDescription("第 "+(i+1)+" 张照片，点击调整顺序或移除，长按拖动");
            tile.setOnClickListener(v->{if(!busy)editPhoto(photo);});
            tile.setOnLongClickListener(v->{
                if(busy)return false;
                v.startDragAndDrop(ClipData.newPlainText("photo",""),new View.DragShadowBuilder(v),photo,0);
                return true;
            });
            tile.setOnDragListener((v,event)-> {
                if(busy)return false;
                switch(event.getAction()) {
                    case DragEvent.ACTION_DRAG_STARTED: return event.getLocalState() instanceof Photo;
                    case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(.45f); return true;
                    case DragEvent.ACTION_DRAG_EXITED: case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1); return true;
                    case DragEvent.ACTION_DROP:
                        Photo moving=(Photo)event.getLocalState();
                        int from=photos.indexOf(moving),to=photos.indexOf(photo);
                        if(from>=0&&to>=0&&from!=to) {photos.remove(from);photos.add(to,moving);refreshStrip();schedulePreview();}
                        v.setAlpha(1); return true;
                }
                return true;
            });
        }
        setBusy(busy,busy?"正在处理…":"");
    }
    void editPhoto(Photo photo) {
        int index=photos.indexOf(photo);
        ArrayList<String> labels=new ArrayList<>(); ArrayList<Integer> actions=new ArrayList<>();
        if(index>0){labels.add("向前移动");actions.add(-1);}
        if(index<photos.size()-1){labels.add("向后移动");actions.add(1);}
        labels.add("移除这张照片");actions.add(0);
        new AlertDialog.Builder(this).setTitle("第 "+(index+1)+" 张照片")
            .setItems(labels.toArray(new String[0]),(d,which)-> {
                if(busy)return;
                int current=photos.indexOf(photo),action=actions.get(which);
                if(current<0)return;
                if(action==0)photos.remove(current); else Collections.swap(photos,current,current+action);
                refreshStrip(); schedulePreview();
            }).setNegativeButton("取消",null).show();
    }
    void chooseGap() {
        int[] values={0,8,16,32};
        new AlertDialog.Builder(this).setTitle("照片间距")
            .setItems(new String[]{"无间距","8 像素","16 像素","32 像素"},(d,i)->{gap=values[i];updateOptions();schedulePreview();}).show();
    }
    void chooseColumns() {
        new AlertDialog.Builder(this).setTitle("网格列数 · 照片等比留白")
            .setItems(new String[]{"2 列","3 列","调整背景颜色"},(d,i)->{
                if(i==2){choosePaper();return;} columns=i+2;updateOptions();schedulePreview();}).show();
    }
    void choosePaper() {
        int[] colors={Color.WHITE,BG,INK};
        new AlertDialog.Builder(this).setTitle("背景颜色")
            .setItems(new String[]{"纯白","暖白","深色"},(d,i)->{paper=colors[i];updateOptions();schedulePreview();}).show();
    }
    void chooseWidth() {
        int[] widths={1080,1440,2048};
        new AlertDialog.Builder(this).setTitle("输出图片总宽度")
            .setItems(new String[]{"1080 px · 日常分享","1440 px · 更清晰","2048 px · 高清"},(d,i)->{
                outputWidth=widths[i];updateOptions();schedulePreview();}).show();
    }
    LayoutEngine.Plan makePlan(List<Photo> source,long pixels,int dimension) {
        ArrayList<LayoutEngine.Size> sizes=new ArrayList<>();
        for(Photo p:source)sizes.add(new LayoutEngine.Size(p.width,p.height));
        return LayoutEngine.plan(sizes,mode,outputWidth,gap,columns,pixels,dimension);
    }
    void schedulePreview() {
        final int token=++generation;
        if(photos.isEmpty()) {preview.setBitmap(null);currentPlan=null;sizeText.setText("等待添加照片");return;}
        ArrayList<Photo> snapshot=new ArrayList<>(photos);
        final LayoutEngine.Plan exportPlan,previewPlan;
        try {
            exportPlan=makePlan(snapshot,LayoutEngine.EXPORT_PIXELS,LayoutEngine.EXPORT_DIMENSION);
            previewPlan=makePlan(snapshot,1_200_000,8000);
        }catch(IllegalArgumentException ex){currentPlan=null;sizeText.setText("请调整间距");preview.setBitmap(null);toast(ex.getMessage());return;}
        currentPlan=exportPlan;
        sizeText.setText("正在更新…");
        final int background=paper;
        ui.postDelayed(()-> {
            if(closed||token!=generation)return;
            worker.execute(()-> {
                Bitmap bitmap=null;
                try {
                    bitmap=Bitmap.createBitmap(previewPlan.width,previewPlan.height,Bitmap.Config.ARGB_8888);
                    Canvas canvas=new Canvas(bitmap);canvas.drawColor(background);
                    Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
                    for(int i=0;i<snapshot.size();i++)drawFit(canvas,snapshot.get(i).thumb,previewPlan.cells.get(i),paint);
                    final Bitmap result=bitmap;
                    ui.post(()-> {
                        if(closed||token!=generation){result.recycle();return;}
                        preview.setBitmap(result);
                        sizeText.setText(exportPlan.width+" × "+exportPlan.height+(exportPlan.reduced?" · 已适配":" px"));
                    });
                }catch(Exception|OutOfMemoryError error) {
                    if(bitmap!=null)bitmap.recycle();
                    ui.post(()->{if(!closed&&token==generation){sizeText.setText("预览失败");toast("无法生成预览，请减少照片后重试");}});
                }
            });
        },120);
    }
    static void drawFit(Canvas canvas,Bitmap bitmap,LayoutEngine.Cell cell,Paint paint) {
        float scale=Math.min(cell.width()/bitmap.getWidth(),cell.height()/bitmap.getHeight());
        float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;
        float x=cell.left+(cell.width()-w)/2,y=cell.top+(cell.height()-h)/2;
        canvas.drawBitmap(bitmap,null,new RectF(x,y,x+w,y+h),paint);
    }
    void exportOptions() {
        if(busy||photos.isEmpty())return;
        if(currentPlan==null){toast("请先调整布局设置");return;}
        LinearLayout panel=column(); panel.setPadding(dp(24),dp(8),dp(24),dp(8));
        TextView details=text(currentPlan.width+" × "+currentPlan.height+" px\n保存到相册 / Pictures / Pinhao",13,MUTED,false);
        details.setLineSpacing(dp(5),1);panel.addView(details);space(panel,12);
        RadioGroup formats=new RadioGroup(this);formats.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton jpgChoice=new RadioButton(this);jpgChoice.setId(100);jpgChoice.setText("JPG · 更小");
        RadioButton pngChoice=new RadioButton(this);pngChoice.setId(101);pngChoice.setText("PNG · 无损");
        formats.addView(jpgChoice,new RadioGroup.LayoutParams(0,-2,1));formats.addView(pngChoice,new RadioGroup.LayoutParams(0,-2,1));
        formats.check(png?101:100);panel.addView(formats);
        if(currentPlan.reduced){space(panel,8);panel.addView(text("图片较长，已自动降低尺寸以控制内存占用。",12,MUTED,false));}
        new AlertDialog.Builder(this).setTitle("导出图片").setView(panel)
            .setNegativeButton("取消",null).setPositiveButton("保存到相册",(d,w)->{png=formats.getCheckedRadioButtonId()==101;exportImage();}).show();
    }
    void exportImage() {
        if(busy||currentPlan==null)return;
        final ArrayList<Photo> snapshot=new ArrayList<>(photos);
        final LayoutEngine.Plan plan=currentPlan; final int background=paper; final boolean lossless=png;
        // Leave headroom for a decoded source, preview, and the Android UI on smaller devices.
        long required=(long)plan.width*plan.height*8 + 24_000_000;
        Runtime runtime=Runtime.getRuntime();
        long available=runtime.maxMemory()-(runtime.totalMemory()-runtime.freeMemory());
        if(required>available){message("图片较大","当前可用内存不足。请降低输出宽度，或减少照片数量后重试。");return;}
        setBusy(true,"正在导出…");
        worker.execute(()-> {
            Bitmap output=null;Uri savedUri=null;
            try {
                output=Bitmap.createBitmap(plan.width,plan.height,Bitmap.Config.ARGB_8888);
                Canvas canvas=new Canvas(output);canvas.drawColor(background);
                Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
                for(int i=0;i<snapshot.size();i++) {
                    if(closed)throw new IOException("操作已中断，请重新导出");
                    Photo photo=snapshot.get(i);LayoutEngine.Cell cell=plan.cells.get(i);
                    final int targetW=Math.max(1,(int)Math.ceil(cell.width())),targetH=Math.max(1,(int)Math.ceil(cell.height()));
                    Bitmap source=null;
                    try {
                        source=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),photo.uri),(decoder,info,src)-> {
                            int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                            double scale=Math.min(1,Math.min((double)targetW/w,(double)targetH/h));
                            decoder.setTargetSize(Math.max(1,(int)Math.round(w*scale)),Math.max(1,(int)Math.round(h*scale)));
                            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
                        drawFit(canvas,source,cell,paint);
                    }finally{if(source!=null)source.recycle();}
                    final int progress=i+1;
                    ui.post(()->{if(!closed)exportButton.setText("正在导出 "+progress+"/"+snapshot.size());});
                }
                String stamp=new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date());
                ContentValues values=new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME,"Pinhao_"+stamp+(lossless?".png":".jpg"));
                values.put(MediaStore.Images.Media.MIME_TYPE,lossless?"image/png":"image/jpeg");
                values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/Pinhao");
                values.put(MediaStore.Images.Media.IS_PENDING,1);
                savedUri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                if(savedUri==null)throw new IOException("无法创建相册文件");
                try(OutputStream stream=getContentResolver().openOutputStream(savedUri)) {
                    if(stream==null||!output.compress(lossless?Bitmap.CompressFormat.PNG:Bitmap.CompressFormat.JPEG,94,stream))
                        throw new IOException("保存失败，请检查手机剩余空间");
                }
                ContentValues ready=new ContentValues();ready.put(MediaStore.Images.Media.IS_PENDING,0);
                if(getContentResolver().update(savedUri,ready,null,null)!=1)throw new IOException("无法完成相册保存");
                final Uri result=savedUri;
                ui.post(()->{if(!closed){lastExport=result;setBusy(false,"");showSaved(result,lossless);}});
            }catch(Exception|OutOfMemoryError error) {
                if(savedUri!=null)try{getContentResolver().delete(savedUri,null,null);}catch(Exception ignored){}
                final String detail=error instanceof OutOfMemoryError?"内存不足，请降低输出宽度或减少照片后重试。":"请检查照片是否仍可读取、手机空间是否足够，然后重试。";
                ui.post(()->{if(!closed){setBusy(false,"");message("导出未完成",detail);}});
            }finally{if(output!=null)output.recycle();}
        });
    }
    void showSaved(Uri uri,boolean lossless) {
        new AlertDialog.Builder(this).setTitle("已保存到相册")
            .setMessage("在相册的 Pinhao 文件夹中查看，也可以直接分享。")
            .setNegativeButton("完成",null).setNeutralButton("查看",(d,w)-> {
                Intent view=new Intent(Intent.ACTION_VIEW);view.setDataAndType(uri,lossless?"image/png":"image/jpeg");
                view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try{startActivity(view);}catch(Exception ex){toast("请到相册的 Pinhao 文件夹查看");}
            }).setPositiveButton("分享",(d,w)-> {
                Intent share=new Intent(Intent.ACTION_SEND);share.setType(lossless?"image/png":"image/jpeg");
                share.putExtra(Intent.EXTRA_STREAM,uri);share.setClipData(ClipData.newRawUri("拼好图图片",uri));
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try{startActivity(Intent.createChooser(share,"分享拼图"));}catch(Exception ex){toast("没有可用的分享应用");}
            }).show();
    }
    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        ArrayList<String> uris=new ArrayList<>();for(Photo p:photos)uris.add(p.uri.toString());
        state.putStringArrayList("photos",uris);state.putInt("mode",mode);state.putInt("gap",gap);
        state.putInt("columns",columns);state.putInt("width",outputWidth);state.putInt("paper",paper);state.putBoolean("png",png);
        if(lastExport!=null)state.putString("exported",lastExport.toString());
    }
    @Override protected void onDestroy(){closed=true;++generation;ui.removeCallbacksAndMessages(null);worker.shutdownNow();super.onDestroy();}

    int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    TextView text(String value,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;
    }
    GradientDrawable shape(int color,int radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    RippleDrawable ripple(int color,int radius,int stroke){return new RippleDrawable(ColorStateList.valueOf(0x18285B47),shape(color,radius,stroke),shape(Color.WHITE,radius,0));}
    TextView button(String label,boolean primary){
        TextView v=text(label,14,primary?Color.WHITE:GREEN,true);v.setGravity(Gravity.CENTER);
        v.setBackground(ripple(primary?GREEN:Color.WHITE,14,primary?0:LINE));v.setClickable(true);v.setFocusable(true);
        v.setPadding(dp(6),dp(5),dp(6),dp(5));v.setMinHeight(dp(42));return v;
    }
    TextView smallButton(String label){TextView v=button(label,false);v.setTextSize(11);v.setMinHeight(dp(38));return v;}
    void space(LinearLayout parent,int height){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
    void toast(String value){Toast.makeText(this,value,Toast.LENGTH_SHORT).show();}
    void message(String title,String body){if(!closed)new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("知道了",null).show();}

    final class PreviewView extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        Bitmap bitmap;
        float zoom=1,offsetX=0,offsetY=0,lastX,lastY,fit=1;
        final ScaleGestureDetector scaler;
        final GestureDetector gestures;
        PreviewView(){
            super(MainActivity.this);setContentDescription("拼图预览，支持双指缩放和拖动，双击复位");
            scaler=new ScaleGestureDetector(MainActivity.this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScale(ScaleGestureDetector detector){
                    float previous=zoom;zoom=Math.max(1,Math.min(10,zoom*detector.getScaleFactor()));
                    float fx=detector.getFocusX()-getWidth()/2f,fy=detector.getFocusY()-getHeight()/2f;
                    offsetX=fx-(fx-offsetX)*zoom/previous;offsetY=fy-(fy-offsetY)*zoom/previous;
                    constrain();invalidate();return true;
                }
            });
            gestures=new GestureDetector(MainActivity.this,new GestureDetector.SimpleOnGestureListener(){
                @Override public boolean onDown(android.view.MotionEvent e){return true;}
                @Override public boolean onDoubleTap(android.view.MotionEvent e){reset();return true;}
                @Override public boolean onSingleTapUp(android.view.MotionEvent e){performClick();if(photos.isEmpty())pickPhotos();return true;}
            });
        }
        void setBitmap(Bitmap value){Bitmap old=bitmap;bitmap=value;reset();if(old!=null&&old!=value)old.recycle();}
        void reset(){zoom=1;offsetX=offsetY=0;invalidate();}
        void constrain(){
            if(bitmap==null)return;
            float maxX=Math.max(0,(bitmap.getWidth()*fit*zoom-getWidth()+dp(24))/2);
            float maxY=Math.max(0,(bitmap.getHeight()*fit*zoom-getHeight()+dp(24))/2);
            offsetX=Math.max(-maxX,Math.min(maxX,offsetX));offsetY=Math.max(-maxY,Math.min(maxY,offsetY));
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            if(bitmap==null){drawEmpty(canvas);return;}
            fit=Math.min((getWidth()-dp(32))/(float)bitmap.getWidth(),(getHeight()-dp(32))/(float)bitmap.getHeight());
            canvas.save();canvas.translate(getWidth()/2f+offsetX,getHeight()/2f+offsetY);canvas.scale(fit*zoom,fit*zoom);
            canvas.drawBitmap(bitmap,-bitmap.getWidth()/2f,-bitmap.getHeight()/2f,paint);canvas.restore();
        }
        void drawEmpty(Canvas canvas){
            float cx=getWidth()/2f,cy=getHeight()/2f-dp(22);
            paint.setColor(0xFFD9E3D3);canvas.save();canvas.rotate(-9,cx,cy);
            canvas.drawRoundRect(cx-dp(43),cy-dp(42),cx+dp(29),cy+dp(33),dp(9),dp(9),paint);canvas.restore();
            paint.setColor(Color.WHITE);canvas.drawRoundRect(cx-dp(28),cy-dp(35),cx+dp(44),cy+dp(40),dp(9),dp(9),paint);
            paint.setColor(0xFFC7D8BE);canvas.drawRoundRect(cx-dp(19),cy-dp(26),cx+dp(35),cy+dp(7),dp(4),dp(4),paint);
            paint.setColor(0xFFE9D1A5);canvas.drawRoundRect(cx-dp(19),cy+dp(13),cx+dp(35),cy+dp(30),dp(4),dp(4),paint);
            paint.setColor(INK);paint.setTextSize(dp(16));paint.setTypeface(Typeface.create("sans-serif-medium",0));paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("把照片，拼在一起",cx,cy+dp(77),paint);
            paint.setTypeface(Typeface.DEFAULT);paint.setColor(MUTED);paint.setTextSize(dp(11));
            canvas.drawText("点击添加照片，开始你的第一张拼图",cx,cy+dp(100),paint);
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent event){
            if(event.getActionMasked()==MotionEvent.ACTION_POINTER_DOWN ||
                    (event.getActionMasked()==MotionEvent.ACTION_DOWN&&zoom>1))
                getParent().requestDisallowInterceptTouchEvent(true);
            scaler.onTouchEvent(event);gestures.onTouchEvent(event);
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN){lastX=event.getX();lastY=event.getY();}
            if(event.getActionMasked()==MotionEvent.ACTION_MOVE){
                if(!scaler.isInProgress()&&event.getPointerCount()==1&&zoom>1){offsetX+=event.getX()-lastX;offsetY+=event.getY()-lastY;constrain();invalidate();}
                lastX=event.getX();lastY=event.getY();
            }
            if(event.getActionMasked()==MotionEvent.ACTION_POINTER_UP){int other=event.getActionIndex()==0?1:0;if(other<event.getPointerCount()){lastX=event.getX(other);lastY=event.getY(other);}}
            if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)
                getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
