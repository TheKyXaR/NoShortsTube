package com.retroman.noshorts;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PlayerActivity extends Activity {
    private static final String PREF="settings";
    private WebView webView;
    private LinearLayout content, recommendations;
    private FrameLayout playerFrame, fullscreenContainer;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private int oldSystemUiVisibility;
    private String videoId="", videoTitle="", channelTitle="", apiKey="";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService executor=Executors.newFixedThreadPool(2);
    private final ArrayList<RelatedVideo> relatedVideos=new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        videoId=getIntent().getStringExtra("videoId");
        videoTitle=getIntent().getStringExtra("videoTitle");
        channelTitle=getIntent().getStringExtra("channelTitle");
        apiKey=getIntent().getStringExtra("apiKey");
        if(apiKey==null||apiKey.isEmpty())apiKey=getSharedPreferences(PREF,0).getString("youtube_api_key","");
        if(videoId==null||!videoId.matches("[A-Za-z0-9_-]{11}")){
            Toast.makeText(this,"Некоректний ID відео",Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if(videoTitle==null)videoTitle="";
        if(channelTitle==null)channelTitle="";
        saveLocalHistory();
        buildPlayerPage();
        loadRecommendations();
    }

    private void saveLocalHistory(){
        try{
            android.content.SharedPreferences prefs=getSharedPreferences(PREF,0);
            JSONArray old=new JSONArray(prefs.getString("local_watch_history","[]"));
            JSONArray updated=new JSONArray();
            JSONObject current=new JSONObject();
            current.put("id",videoId);current.put("title",videoTitle);current.put("channel",channelTitle);
            current.put("thumb",getIntent().getStringExtra("thumb")==null?"":getIntent().getStringExtra("thumb"));
            current.put("channelId",getIntent().getStringExtra("channelId")==null?"":getIntent().getStringExtra("channelId"));
            updated.put(current);
            for(int i=0;i<old.length()&&updated.length()<100;i++){
                JSONObject item=old.optJSONObject(i);
                if(item!=null&&!videoId.equals(item.optString("id")))updated.put(item);
            }
            prefs.edit().putString("local_watch_history",updated.toString()).apply();
        }catch(Exception ignored){}
    }

    private int dp(float value){
        return (int)(value*getResources().getDisplayMetrics().density+0.5f);
    }

    private TextView label(String value,int size,int color,boolean bold){
        TextView t=new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if(bold)t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private void buildPlayerPage(){
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.BLACK);
        content=new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(Color.BLACK);
        scroll.addView(content);
        setContentView(scroll);

        playerFrame=new FrameLayout(this);
        playerFrame.setBackgroundColor(Color.BLACK);
        content.addView(playerFrame,new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,dp(220)));

        webView=new WebView(this);
        playerFrame.addView(webView,new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT));
        TextView rotateButton=label("↻",24,Color.WHITE,true);
        rotateButton.setGravity(Gravity.CENTER);
        rotateButton.setBackgroundColor(0x99000000);
        FrameLayout.LayoutParams rotateParams=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.END);
        rotateParams.setMargins(0,dp(8),dp(8),0);
        playerFrame.addView(rotateButton,rotateParams);
        rotateButton.setOnClickListener(v->{
            int current=getResources().getConfiguration().orientation;
            if(current==android.content.res.Configuration.ORIENTATION_LANDSCAPE){
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            }else{
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            }
        });
        WebSettings settings=webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportMultipleWindows(false);
        webView.setBackgroundColor(Color.BLACK);
        final float[] swipeStart=new float[]{0f,0f};
        webView.setOnTouchListener((view,event)->{
            if(event.getAction()==android.view.MotionEvent.ACTION_DOWN){
                swipeStart[0]=event.getX();swipeStart[1]=event.getY();
            }else if(event.getAction()==android.view.MotionEvent.ACTION_UP){
                float dx=event.getX()-swipeStart[0],dy=event.getY()-swipeStart[1];
                if(Math.abs(dx)>dp(110)&&Math.abs(dx)>Math.abs(dy)*1.3f){
                    finish();
                }
            }
            return false;
        });
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient(){
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback){
                if(customView!=null){
                    callback.onCustomViewHidden();
                    return;
                }
                customView=view;
                customViewCallback=callback;
                oldSystemUiVisibility=getWindow().getDecorView().getSystemUiVisibility();
                fullscreenContainer=new FrameLayout(PlayerActivity.this);
                fullscreenContainer.setBackgroundColor(Color.BLACK);
                fullscreenContainer.addView(view,new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT));
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                        |View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        |View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        |View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        |View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        |View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
                addContentView(fullscreenContainer,new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT));
            }

            @Override
            public void onHideCustomView(){
                hideCustomView();
            }
        });

        String appOrigin="https://com.retroman.noshorts";
        String encodedOrigin=URLEncoder.encode(appOrigin,StandardCharsets.UTF_8);
        String playerUrl="https://www.youtube.com/embed/"+videoId
                +"?playsinline=1&enablejsapi=1&origin="+encodedOrigin;
        String html="<!doctype html><html><head>"
                +"<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1\">"
                +"<meta name=\"referrer\" content=\"strict-origin-when-cross-origin\">"
                +"<style>html,body{margin:0;padding:0;background:#000;width:100%;height:100%;overflow:hidden;}"
                +"iframe{display:block;width:100%;height:100%;border:0;}</style>"
                +"</head><body><iframe src=\""+playerUrl+"\" title=\"YouTube video player\" "
                +"referrerpolicy=\"strict-origin-when-cross-origin\" "
                +"allow=\"accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share\" "
                +"allowfullscreen></iframe></body></html>";
        webView.loadDataWithBaseURL(appOrigin+"/",html,"text/html",StandardCharsets.UTF_8.name(),null);

        if(!videoTitle.isEmpty()){
            TextView title=label(videoTitle,17,Color.WHITE,true);
            title.setPadding(dp(14),dp(14),dp(14),dp(4));
            content.addView(title);
        }
        if(!channelTitle.isEmpty()){
            TextView channel=label(channelTitle,13,0xffbbbbbb,false);
            channel.setPadding(dp(14),dp(2),dp(14),dp(12));
            content.addView(channel);
        }
        TextView heading=label("Схожі відео",18,Color.WHITE,true);
        heading.setPadding(dp(14),dp(16),dp(14),dp(10));
        content.addView(heading);
        recommendations=new LinearLayout(this);
        recommendations.setOrientation(LinearLayout.VERTICAL);
        recommendations.setPadding(dp(10),0,dp(10),dp(20));
        content.addView(recommendations);
        TextView loading=label("Шукаю відео за схожою тематикою…",14,0xffaaaaaa,false);
        loading.setPadding(dp(4),dp(8),dp(4),dp(16));
        recommendations.addView(loading);
    }

    private void hideCustomView(){
        if(customView==null)return;
        if(fullscreenContainer!=null){
            ViewGroup parent=(ViewGroup)fullscreenContainer.getParent();
            if(parent!=null)parent.removeView(fullscreenContainer);
            fullscreenContainer=null;
        }
        customView=null;
        if(customViewCallback!=null){
            customViewCallback.onCustomViewHidden();
            customViewCallback=null;
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(oldSystemUiVisibility);
    }

    @Override
    public void onBackPressed(){
        if(customView!=null){
            hideCustomView();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause(){
        if(webView!=null)webView.onPause();
        super.onPause();
    }

    @Override
    protected void onResume(){
        super.onResume();
        if(webView!=null)webView.onResume();
    }

    private void loadRecommendations(){
        if(apiKey==null||apiKey.isEmpty()){
            showRecommendationMessage("Додай YouTube API key у налаштуваннях, щоб завантажити схожі відео.");
            return;
        }
        String cacheKey="related_videos_"+videoId;
        String cached=getSharedPreferences(PREF,0).getString(cacheKey,"");
        if(!cached.isEmpty()){
            try{
                JSONArray array=new JSONArray(cached);
                ArrayList<RelatedVideo> parsed=parseRecommendations(array);
                if(!parsed.isEmpty()){
                    renderRecommendations(parsed);
                    return;
                }
            }catch(Exception ignored){}
        }
        executor.execute(()->{
            try{
                String query=videoTitle.isEmpty()?channelTitle:videoTitle;
                if(query==null||query.trim().isEmpty())query=channelTitle;
                if(query==null||query.trim().isEmpty())throw new Exception("Немає назви відео для пошуку.");
                String url="https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=12"
                        +"&videoEmbeddable=true&regionCode=PL&q="+URLEncoder.encode(query,"UTF-8")
                        +"&key="+URLEncoder.encode(apiKey,"UTF-8");
                JSONObject data=getJson(url);
                JSONArray items=data.optJSONArray("items");
                JSONArray cacheArray=new JSONArray();
                ArrayList<RelatedVideo> found=new ArrayList<>();
                HashSet<String> seen=new HashSet<>();
                if(items!=null)for(int i=0;i<items.length();i++){
                    JSONObject item=items.getJSONObject(i);
                    JSONObject idObject=item.optJSONObject("id");
                    JSONObject snippet=item.optJSONObject("snippet");
                    String id=idObject==null?"":idObject.optString("videoId","");
                    if(id.isEmpty()||id.equals(videoId)||!seen.add(id)||snippet==null)continue;
                    JSONObject thumbnails=snippet.optJSONObject("thumbnails");
                    JSONObject medium=thumbnails==null?null:thumbnails.optJSONObject("medium");
                    if(medium==null&&thumbnails!=null)medium=thumbnails.optJSONObject("high");
                    RelatedVideo v=new RelatedVideo();
                    v.id=id;
                    v.title=snippet.optString("title","");
                    v.channel=snippet.optString("channelTitle","");
                    v.thumb=medium==null?"":medium.optString("url","");
                    found.add(v);
                    JSONObject entry=new JSONObject();
                    entry.put("id",v.id);entry.put("title",v.title);
                    entry.put("channel",v.channel);entry.put("thumb",v.thumb);
                    cacheArray.put(entry);
                }
                if(!found.isEmpty()){
                    getSharedPreferences(PREF,0).edit().putString(cacheKey,cacheArray.toString()).apply();
                    handler.post(()->renderRecommendations(found));
                }else handler.post(()->showRecommendationMessage("Не вдалося знайти схожі відео."));
            }catch(Exception e){
                handler.post(()->showRecommendationMessage("Не вдалося завантажити рекомендації: "+e.getMessage()));
            }
        });
    }

    private JSONObject getJson(String address)throws Exception{
        HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(15000);
        try{
            int code=connection.getResponseCode();
            InputStream stream=code>=200&&code<300?connection.getInputStream():connection.getErrorStream();
            ByteArrayOutputStream output=new ByteArrayOutputStream();
            if(stream!=null){
                byte[] buffer=new byte[8192];
                int count;
                while((count=stream.read(buffer))>0)output.write(buffer,0,count);
            }
            String body=output.toString("UTF-8");
            if(code<200||code>=300)throw new Exception("YouTube API HTTP "+code+": "+body);
            return new JSONObject(body);
        }finally{
            connection.disconnect();
        }
    }

    private ArrayList<RelatedVideo> parseRecommendations(JSONArray array)throws Exception{
        ArrayList<RelatedVideo> result=new ArrayList<>();
        for(int i=0;i<array.length();i++){
            JSONObject item=array.getJSONObject(i);
            RelatedVideo v=new RelatedVideo();
            v.id=item.optString("id","");
            v.title=item.optString("title","");
            v.channel=item.optString("channel","");
            v.thumb=item.optString("thumb","");
            if(!v.id.isEmpty()&&!v.id.equals(videoId))result.add(v);
        }
        return result;
    }

    private void renderRecommendations(ArrayList<RelatedVideo> videos){
        recommendations.removeAllViews();
        for(RelatedVideo video:videos){
            LinearLayout row=new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0,dp(6),0,dp(6));
            ImageView thumbnail=new ImageView(this);
            thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbnail.setBackgroundColor(0xff333333);
            row.addView(thumbnail,new LinearLayout.LayoutParams(dp(144),dp(82)));
            LinearLayout textBox=new LinearLayout(this);
            textBox.setOrientation(LinearLayout.VERTICAL);
            textBox.setPadding(dp(10),0,dp(4),0);
            TextView title=label(video.title,14,Color.WHITE,true);
            title.setMaxLines(2);
            TextView channel=label(video.channel,12,0xffaaaaaa,false);
            channel.setMaxLines(1);
            textBox.addView(title);
            textBox.addView(channel);
            row.addView(textBox,new LinearLayout.LayoutParams(0,-2,1));
            row.setOnClickListener(v->{
                android.content.Intent intent=new android.content.Intent(this,PlayerActivity.class);
                intent.putExtra("videoId",video.id);
                intent.putExtra("videoTitle",video.title);
                intent.putExtra("channelTitle",video.channel);
                intent.putExtra("apiKey",apiKey);
                startActivity(intent);
            });
            recommendations.addView(row);
            if(!video.thumb.isEmpty())loadThumbnail(video.thumb,thumbnail);
            View divider=new View(this);
            divider.setBackgroundColor(0xff333333);
            recommendations.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        }
    }

    private void showRecommendationMessage(String message){
        if(recommendations==null)return;
        recommendations.removeAllViews();
        TextView t=label(message,14,0xffaaaaaa,false);
        t.setPadding(dp(4),dp(8),dp(4),dp(16));
        recommendations.addView(t);
    }

    private void loadThumbnail(String address,ImageView target){
        executor.execute(()->{
            try{
                HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
                connection.setConnectTimeout(10000);
                Bitmap bitmap=android.graphics.BitmapFactory.decodeStream(connection.getInputStream());
                connection.disconnect();
                if(bitmap!=null)handler.post(()->target.setImageBitmap(bitmap));
            }catch(Exception ignored){}
        });
    }

    @Override
    protected void onDestroy(){
        if(webView!=null){
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.destroy();
            webView=null;
        }
        executor.shutdownNow();
        super.onDestroy();
    }

    private static class RelatedVideo{
        String id="",title="",channel="",thumb="";
    }
}
