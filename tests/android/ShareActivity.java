package com.pinhao.fixture;
import android.app.Activity;
import android.os.Bundle;
import android.content.*;
import android.net.Uri;
import java.util.ArrayList;
public class ShareActivity extends Activity {
 public void onCreate(Bundle b){super.onCreate(b);
  String[] files={"01-blue.jpg","02-green.png","03-warm-rotated.jpg"};
  int count=getIntent().getIntExtra("count",1),offset=getIntent().getIntExtra("offset",0);
  ArrayList<Uri> uris=new ArrayList<>();
  for(int i=0;i<count;i++)uris.add(Uri.parse("content://com.pinhao.fixture.images/"+files[(offset+i)%3]));
  Intent share=new Intent(count==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE).setType("image/*");
  if(count==1)share.putExtra(Intent.EXTRA_STREAM,uris.get(0));else share.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);
  ClipData clip=ClipData.newRawUri("fixtures",uris.get(0));for(int i=1;i<uris.size();i++)clip.addItem(new ClipData.Item(uris.get(i)));
  share.setClipData(clip);share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
  if(getIntent().getBooleanExtra("text",false)){share=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,"https://example.com/test");}
  share.setClassName("com.pinhao.app","com.pinhao.app.MainActivity");startActivity(share);finish();
 }
}
