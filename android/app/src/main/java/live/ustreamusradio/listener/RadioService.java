package live.ustreamusradio.listener;
import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;

public final class RadioService extends Service {
    static final String PLAY="live.ustreamusradio.listener.PLAY", STOP="live.ustreamusradio.listener.STOP", CHANNEL="live-radio";
    static volatile String state="idle"; static boolean isActive(){return "playing".equals(state)||"connecting".equals(state);}
    private final Handler h=new Handler(Looper.getMainLooper()); private final ExecutorService worker=Executors.newSingleThreadExecutor(); private MediaPlayer player; private MediaSession session; private AudioManager manager; private AudioFocusRequest focus; private int generation=0; private int retry=0; private String title="UstreamUsRadio",artist="Live radio";
    private final AudioManager.OnAudioFocusChangeListener focusListener=change->{if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)stopRadio();else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){if(player!=null)player.setVolume(.3f,.3f);}else if(change==AudioManager.AUDIOFOCUS_GAIN&&player!=null)player.setVolume(1f,1f);};
    @Override public void onCreate(){super.onCreate();
        manager=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel(CHANNEL,"Live radio",NotificationManager.IMPORTANCE_LOW);c.setDescription("Playback and lock-screen controls");getSystemService(NotificationManager.class).createNotificationChannel(c);}
        session=new MediaSession(this,"UstreamUsRadio");session.setCallback(new MediaSession.Callback(){@Override public void onPlay(){begin();}@Override public void onPause(){stopRadio();}@Override public void onStop(){stopRadio();}});session.setActive(true);
    }
    @Override public int onStartCommand(Intent i,int f,int id){if(i==null){stopSelf();return START_NOT_STICKY;}if(STOP.equals(i.getAction()))stopRadio();else if(PLAY.equals(i.getAction()))begin();return START_NOT_STICKY;}
    private boolean requestFocus(){if(Build.VERSION.SDK_INT>=26){focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setOnAudioFocusChangeListener(focusListener).build();return manager.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}return manager.requestAudioFocus(focusListener,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}
    private void begin(){if(isActive())return;state="connecting";startForeground(17,notification());if(!requestFocus()){fail();return;}retry=0;connect(++generation);}
    private void connect(final int token){if(token!=generation)return;state="connecting";publish();worker.execute(()->{try{
        JSONObject j=fetch();String raw=j.optString("streamUrl","");URI uri=URI.create(raw);if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null)throw new IOException("HTTPS stream unavailable");JSONObject track=j.optJSONObject("track");String t=track==null?"UstreamUsRadio":track.optString("title","UstreamUsRadio"),a=track==null?"Live radio":track.optString("artist","Live radio");h.post(()->{if(token==generation){title=t;artist=a;prepare(raw,token);}});
    }catch(Exception e){h.post(()->reconnect(token));}});}
    private JSONObject fetch() throws Exception {HttpURLConnection c=(HttpURLConnection)new URL(MainActivity.HOME+"now.json").openConnection();c.setConnectTimeout(10000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);try{if(c.getResponseCode()!=200)throw new IOException("Station unavailable");try(InputStream in=c.getInputStream()){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] x=new byte[4096];int n;while((n=in.read(x))>0){b.write(x,0,n);if(b.size()>1048576)throw new IOException("Response too large");}return new JSONObject(b.toString("UTF-8"));}}finally{c.disconnect();}}
    private void prepare(String url,int token){releasePlayer();try{MediaPlayer p=new MediaPlayer();player=p;p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());p.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);p.setDataSource(url);p.setOnPreparedListener(x->{if(token!=generation||x!=player)return;x.start();state="playing";retry=0;publish();});p.setOnErrorListener((x,w,e)->{if(token==generation)reconnect(token);return true;});p.setOnCompletionListener(x->reconnect(token));p.prepareAsync();h.postDelayed(()->{if(token==generation&&player==p&&"connecting".equals(state))reconnect(token);},25000);}catch(Exception e){reconnect(token);}}
    private void reconnect(int token){if(token!=generation||!isActive())return;releasePlayer();if(++retry>3){fail();return;}state="connecting";publish();final int next=++generation;h.postDelayed(()->connect(next),Math.min(8000,1000L<<retry));}
    private void publish(){if(session!=null){int s="playing".equals(state)?PlaybackState.STATE_PLAYING:"connecting".equals(state)?PlaybackState.STATE_BUFFERING:PlaybackState.STATE_STOPPED;session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_STOP|PlaybackState.ACTION_PLAY_PAUSE).setState(s,PlaybackState.PLAYBACK_POSITION_UNKNOWN,s==PlaybackState.STATE_PLAYING?1f:0f).build());session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,artist).build());}if(isActive())getSystemService(NotificationManager.class).notify(17,notification());}
    private Notification notification(){Intent open=new Intent(this,MainActivity.class);PendingIntent activity=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);Intent stop=new Intent(this,RadioService.class).setAction(STOP);PendingIntent action=PendingIntent.getService(this,1,stop,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);b.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(title).setContentText("connecting".equals(state)?"Connecting to live radio…":artist).setContentIntent(activity).setOngoing(true).setVisibility(Notification.VISIBILITY_PUBLIC).addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause,"Stop",action).build());if(session!=null)b.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0));return b.build();}
    private void releasePlayer(){MediaPlayer p=player;player=null;if(p!=null)try{p.release();}catch(Exception ignored){}}
    private void abandon(){if(manager!=null){if(Build.VERSION.SDK_INT>=26&&focus!=null)manager.abandonAudioFocusRequest(focus);else manager.abandonAudioFocus(focusListener);}}
    private void stopRadio(){++generation;releasePlayer();state="idle";abandon();publish();stopForeground(true);stopSelf();}
    private void fail(){++generation;releasePlayer();state="error";abandon();publish();stopForeground(true);stopSelf();}
    @Override public void onDestroy(){++generation;releasePlayer();abandon();if(session!=null)session.release();h.removeCallbacksAndMessages(null);worker.shutdownNow();if(!"error".equals(state))state="idle";super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
