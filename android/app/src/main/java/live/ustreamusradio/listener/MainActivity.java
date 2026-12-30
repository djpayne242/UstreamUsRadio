package live.ustreamusradio.listener;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.webkit.*;
import android.view.*;
import android.widget.*;
import java.io.*;

public final class MainActivity extends Activity {
    static final String HOME="https://ustreamusradio.live/listen-app/";
    private WebView web; private FrameLayout root; private final Handler handler=new Handler(Looper.getMainLooper()); private String bridge="";
    private final Runnable sync=new Runnable(){public void run(){if(web!=null&&trusted(web.getUrl()))web.evaluateJavascript("window.__usrNativeState&&window.__usrNativeState("+org.json.JSONObject.quote(RadioService.state)+")",null);handler.postDelayed(this,900);}};
    static boolean trusted(String s){if(s==null)return false;Uri u=Uri.parse(s);return "https".equals(u.getScheme())&&"ustreamusradio.live".equalsIgnoreCase(u.getHost())&&u.getPort()==-1&&u.getPath()!=null&&u.getPath().startsWith("/listen-app/");}
    @Override public void onCreate(Bundle b){super.onCreate(b);
        getWindow().setStatusBarColor(Color.rgb(21,22,25));getWindow().setNavigationBarColor(Color.rgb(21,22,25));
        root=new FrameLayout(this);root.setBackgroundColor(Color.rgb(21,22,25));
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(a.left,a.top,a.right,a.bottom);return i;});
        setContentView(root);web=new WebView(this);root.addView(web,new FrameLayout.LayoutParams(-1,-1));
        web.setBackgroundColor(Color.rgb(21,22,25));
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setMediaPlaybackRequiresUserGesture(true);
        try(InputStream in=getAssets().open("bridge.js")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))>0)out.write(bytes,0,n);bridge=out.toString("UTF-8");}catch(IOException ex){}
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){if(!r.isForMainFrame())return false;Uri u=r.getUrl();String url=u.toString();
                if("usrnative".equals(u.getScheme())){if(trusted(v.getUrl())&&"toggle".equals(u.getHost()))toggle();return true;}
                if(trusted(url))return false;
                if("https".equals(u.getScheme())||"mailto".equals(u.getScheme())){try{startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(ActivityNotFoundException e){Toast.makeText(MainActivity.this,"Cannot open this link",Toast.LENGTH_SHORT).show();}}return true;}
            @Override public void onPageFinished(WebView v,String url){if(trusted(url)){v.evaluateJavascript(bridge+"\nwindow.__usrNativeState&&window.__usrNativeState("+org.json.JSONObject.quote(RadioService.state)+");",null);}}
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())Toast.makeText(MainActivity.this,"Connection unavailable. Check your internet and reopen the app.",Toast.LENGTH_LONG).show();}
        });
        web.setWebChromeClient(new WebChromeClient());
        if(b!=null)web.restoreState(b);else web.loadUrl(HOME);
        root.requestApplyInsets();
    }
    private void toggle(){Intent i=new Intent(this,RadioService.class);i.setAction(RadioService.isActive()?RadioService.STOP:RadioService.PLAY);if(RadioService.isActive())startService(i);else if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);}
    @Override protected void onResume(){super.onResume();if(web!=null)web.onResume();handler.removeCallbacks(sync);handler.post(sync);}
    @Override protected void onPause(){handler.removeCallbacks(sync);if(web!=null)web.onPause();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){if(web!=null)web.saveState(out);super.onSaveInstanceState(out);}
    @Override public void onBackPressed(){if(web!=null&&web.canGoBack())web.goBack();else super.onBackPressed();}
    @Override protected void onDestroy(){handler.removeCallbacks(sync);if(web!=null){root.removeView(web);web.destroy();web=null;}super.onDestroy();}
}
