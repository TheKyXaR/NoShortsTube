package com.retroman.noshorts;

import android.app.*;
import android.accounts.Account;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.RevokeAccessRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;

import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final String PREF="settings", KEY="youtube_api_key";
    private static final String SCOPE_YOUTUBE="https://www.googleapis.com/auth/youtube.force-ssl";
    private static final int AUTH_REQUEST=701;
    private LinearLayout root, list;
    private AutoCompleteTextView searchBox;
    private Runnable searchSuggestionTask;
    private Switch channelSearchSwitch;
    private final ArrayList<Channel> localChannels=new ArrayList<>();
    private final ArrayList<Playlist> searchPlaylists=new ArrayList<>();
    private String apiKey="", accessToken="", pendingAction="", googleAccountEmail="";
    private String pendingChannelId="";
    private int maxShortSeconds=180;
    private boolean filterHashtag=true;
    private boolean darkTheme=false;
    private boolean googleLoggedOut=true;
    private String selectedCategoryId=null;
    private final HashSet<String> subscribedChannelIds=new HashSet<>();
    private String currentMode="popular", currentQuery="", currentChannelId="", nextPageToken="";
    private int currentPage=1, totalPages=1;
    private final ArrayList<Video> popularFeed=new ArrayList<>();
    private boolean popularFeedLoaded=false;
    private String uploadsPlaylistId="";
    private int pageBg, surfaceBg, primaryText, secondaryText, dividerColor, chipBg, inputBg;
    private final ExecutorService executor=Executors.newFixedThreadPool(3);
    private final Handler handler=new Handler(Looper.getMainLooper());

    @Override public void onCreate(Bundle b){
        darkTheme=getSharedPreferences(PREF,0).getBoolean("dark_theme",false);
        setTheme(darkTheme?R.style.AppThemeDark:R.style.AppTheme);
        super.onCreate(b);
        applyPalette();
        apiKey=getSharedPreferences(PREF,0).getString(KEY,"");
        googleAccountEmail=getSharedPreferences(PREF,0).getString("google_account_email","");
        googleLoggedOut=!getSharedPreferences(PREF,0).getBoolean("oauth_connected",false);
        maxShortSeconds=getSharedPreferences(PREF,0).getInt("max_short_seconds",180);
        filterHashtag=getSharedPreferences(PREF,0).getBoolean("filter_hashtag",true);
        subscribedChannelIds.addAll(getSharedPreferences(PREF,0).getStringSet("subscribed_channel_ids",new HashSet<>()));
        loadLocalChannels();
        build();
        if(apiKey.isEmpty()) showSetup(); else renderChannels(localChannels);
    }

    private void applyPalette(){
        pageBg=darkTheme?0xff121212:0xffffffff;
        surfaceBg=darkTheme?0xff1e1e1e:0xffffffff;
        primaryText=darkTheme?0xfff2f2f2:0xff171717;
        secondaryText=darkTheme?0xffb0b0b0:0xff666666;
        dividerColor=darkTheme?0xff303030:0xffe5e5e5;
        chipBg=darkTheme?0xff303030:0xffeeeeee;
        inputBg=darkTheme?0xff292929:0xfff1f1f1;
    }
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}

    private void build(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(pageBg);setContentView(root);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(dp(16),dp(10),dp(12),dp(10));bar.setBackgroundColor(surfaceBg);
        TextView logo=text("▶ NoShorts",22,0xffd32f2f,true);bar.addView(logo,new LinearLayout.LayoutParams(0,dp(42),1));logo.setOnClickListener(v->openSubscriptionsHome());
        TextView account=text(getSharedPreferences(PREF,0).getBoolean("oauth_connected",false)?"Google ✓":"Увійти",14,primaryText,true);account.setGravity(Gravity.CENTER);account.setOnClickListener(v->{if(getSharedPreferences(PREF,0).getBoolean("oauth_connected",false))new AlertDialog.Builder(this).setTitle("Google").setMessage(googleAccountEmail.isEmpty()?"Підключений Google-акаунт":"Підключено: "+googleAccountEmail).setNegativeButton("Закрити",null).setPositiveButton("Вийти",(d,w)->logoutGoogle(account)).show();else authorize("signin");});bar.addView(account,new LinearLayout.LayoutParams(dp(76),dp(42)));
        TextView history=text("◷",24,primaryText,true);history.setGravity(Gravity.CENTER);history.setOnClickListener(v->showLocalHistory());bar.addView(history,new LinearLayout.LayoutParams(dp(38),dp(42)));TextView settings=text("⚙",25,primaryText,true);settings.setGravity(Gravity.CENTER);settings.setOnClickListener(v->showSetup());bar.addView(settings,new LinearLayout.LayoutParams(dp(42),dp(42)));root.addView(bar);
        LinearLayout search=new LinearLayout(this);search.setPadding(dp(12),dp(5),dp(12),dp(10));search.setGravity(Gravity.CENTER_VERTICAL);search.setBackgroundColor(surfaceBg);
        searchBox=new AutoCompleteTextView(this);searchBox.setSingleLine(true);searchBox.setThreshold(2);searchBox.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_dropdown_item_1line,new ArrayList<>()));searchBox.setTextSize(15);searchBox.setTextColor(primaryText);searchBox.setHintTextColor(secondaryText);searchBox.setHint("Пошук на YouTube");searchBox.setPadding(dp(14),0,dp(10),0);searchBox.setBackground(bg(inputBg,24));search.addView(searchBox,new LinearLayout.LayoutParams(0,dp(44),1));
        TextView go=text("⌕",28,primaryText,true);go.setGravity(Gravity.CENTER);go.setOnClickListener(v->search());search.addView(go,new LinearLayout.LayoutParams(dp(42),dp(44)));
        channelSearchSwitch=new Switch(this);channelSearchSwitch.setText("Канали");channelSearchSwitch.setTextSize(11);channelSearchSwitch.setTextColor(primaryText);search.addView(channelSearchSwitch,new LinearLayout.LayoutParams(-2,dp(44)));
        channelSearchSwitch.setOnCheckedChangeListener((button,checked)->{searchBox.setHint(checked?"Пошук у моїх каналах":"Пошук на YouTube");if(checked)filterLocalChannels(searchBox.getText().toString());});
        searchBox.setOnEditorActionListener((v,a,e)->{search();return true;});
        searchBox.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence value,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence value,int start,int before,int count){
                if(searchSuggestionTask!=null)handler.removeCallbacks(searchSuggestionTask);
                String query=value.toString().trim();
                if(query.length()<2||channelSearchSwitch.isChecked())return;
                searchSuggestionTask=()->loadSearchSuggestions(query);
                handler.postDelayed(searchSuggestionTask,350);
            }
            @Override public void afterTextChanged(Editable value){}
        });
        root.addView(search);
        ScrollView sv=new ScrollView(this);sv.setFillViewport(true);list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);list.setBackgroundColor(pageBg);list.setPadding(0,dp(4),0,dp(24));sv.addView(list);root.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
    }

    private void showSetup(){
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),dp(18),dp(20),dp(18));box.setBackgroundColor(surfaceBg);
        TextView heading=text("Налаштування NoShorts",20,primaryText,true);box.addView(heading);
        Switch themeSwitch=new Switch(this);themeSwitch.setText("Темна тема");themeSwitch.setTextColor(primaryText);themeSwitch.setChecked(darkTheme);box.addView(themeSwitch);
        box.addView(text("YouTube Data API v3 key",14,secondaryText,false));EditText key=new EditText(this);key.setSingleLine(true);key.setTextColor(primaryText);key.setHintTextColor(secondaryText);key.setHint("API key");key.setText(apiKey);box.addView(key);
        box.addView(text("Максимальна тривалість відео, яке приховувати (секунди). 0 — вимкнути фільтр за тривалістю.",13,secondaryText,false));EditText seconds=new EditText(this);seconds.setTextColor(primaryText);seconds.setInputType(2);seconds.setSingleLine(true);seconds.setText(String.valueOf(maxShortSeconds));box.addView(seconds);
        CheckBox hashtag=new CheckBox(this);hashtag.setTextColor(primaryText);hashtag.setText("Приховувати відео з #shorts у назві або описі");hashtag.setChecked(filterHashtag);box.addView(hashtag);
        box.addView(text("Примітка: API не повертає достовірний прапорець Shorts або орієнтацію відео. Фільтр є евристичним.",12,secondaryText,false));
        TextView developerCredit=text("dev gpt Asctra",12,secondaryText,false);developerCredit.setGravity(Gravity.CENTER);developerCredit.setPadding(0,dp(8),0,dp(4));box.addView(developerCredit,new LinearLayout.LayoutParams(-1,-2));
        Button syncButton=new Button(this);syncButton.setText("Синхронізувати підписки");box.addView(syncButton);syncButton.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Синхронізація підписок").setMessage("Точно хочеш синхронізувати підписки з YouTube? Це виконає запити до API.").setNegativeButton("пізда",null).setPositiveButton("да",(dialog,which)->{if(googleLoggedOut||accessToken.isEmpty())authorize("subscriptions");else fetchSubscriptions();}).show());
        new AlertDialog.Builder(this).setView(box).setPositiveButton("Зберегти",(d,w)->{
            apiKey=key.getText().toString().trim();try{maxShortSeconds=Math.max(0,Math.min(3600,Integer.parseInt(seconds.getText().toString().trim())));}catch(Exception e){maxShortSeconds=180;}
            filterHashtag=hashtag.isChecked();boolean newDark=themeSwitch.isChecked();
            getSharedPreferences(PREF,0).edit().putString(KEY,apiKey).putInt("max_short_seconds",maxShortSeconds).putBoolean("filter_hashtag",filterHashtag).putBoolean("dark_theme",newDark).apply();
            if(newDark!=darkTheme){recreate();return;}
            if(!apiKey.isEmpty())loadSubscriptions();
        }).setNeutralButton("Від'єднати Google",(d,w)->disconnectGoogle()).setNegativeButton("Скасувати",null).show();
    }

    private void search(){String q=searchBox.getText().toString().trim();if(!q.isEmpty()){((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(searchBox.getWindowToken(),0);if(channelSearchSwitch!=null&&channelSearchSwitch.isChecked())filterLocalChannels(q);else searchFor(q);}}
    private void searchFor(String q){searchBox.dismissDropDown();requestVideos("search",q,null);}
    private void loadSearchSuggestions(String query){
        executor.execute(()->{
            try{
                String address="https://suggestqueries.google.com/complete/search?client=youtube&ds=yt&q="+enc(query);
                HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
                connection.setConnectTimeout(5000);connection.setReadTimeout(5000);
                try{
                    ByteArrayOutputStream output=new ByteArrayOutputStream();
                    InputStream stream=connection.getInputStream();byte[] buffer=new byte[2048];int count;
                    while((count=stream.read(buffer))>0)output.write(buffer,0,count);
                    JSONArray response=new JSONArray(output.toString("UTF-8"));
                    JSONArray suggestions=response.optJSONArray(1);
                    ArrayList<String> values=new ArrayList<>();
                    if(suggestions!=null)for(int i=0;i<suggestions.length();i++){
                        Object suggestion=suggestions.opt(i);
                        String value=suggestion instanceof JSONArray?((JSONArray)suggestion).optString(0):String.valueOf(suggestion);
                        if(!value.isEmpty()&&!"null".equals(value))values.add(value);
                    }
                    handler.post(()->{
                        if(!query.equals(searchBox.getText().toString().trim()))return;
                        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_dropdown_item_1line,values);
                        searchBox.setAdapter(adapter);
                        if(!values.isEmpty()&&searchBox.hasFocus())searchBox.showDropDown();
                    });
                }finally{connection.disconnect();}
            }catch(Exception ignored){}
        });
    }
    private void loadPopular(){loadPopular(null);}
    private void loadPopular(String categoryId){selectedCategoryId=categoryId;popularFeed.clear();popularFeedLoaded=false;requestVideos("popular","",null);}
    private void loadChannel(String channelId,String title){uploadsPlaylistId="";requestVideos("channel",title,channelId);}
    private void status(String s){list.removeAllViews();TextView t=text(s,15,secondaryText,false);t.setPadding(dp(18),dp(25),dp(18),dp(25));list.addView(t);}
    
    private void authorize(String action){
        if(apiKey.isEmpty()){showSetup();return;}
        pendingAction=action;
        AuthorizationRequest request=AuthorizationRequest.builder().setRequestedScopes(Collections.singletonList(new Scope(SCOPE_YOUTUBE))).build();
        Identity.getAuthorizationClient(this).authorize(request).addOnSuccessListener(result->{
            if(result.hasResolution()){
                try{
                    if(result.getPendingIntent()==null)throw new IllegalStateException("Google не повернув PendingIntent для авторизації.");
                    startIntentSenderForResult(result.getPendingIntent().getIntentSender(),AUTH_REQUEST,null,0,0,0);
                }
                catch(Exception e){status("Не вдалося відкрити авторизацію: "+e.getMessage());}
            }else acceptAuthorization(result);
        }).addOnFailureListener(e->status("Помилка Google OAuth: "+e.getMessage()+". Перевір Google Play services та налаштування OAuth у Google Cloud."));
    }

    private void acceptAuthorization(AuthorizationResult result){
        accessToken=result.getAccessToken();
        if(accessToken==null||accessToken.isEmpty()){status("Google не повернув access token. Спробуй увійти ще раз.");return;}
        // AuthorizationResult exposes the selected Google account through this compatibility method.
        try {
            com.google.android.gms.auth.api.signin.GoogleSignInAccount account = result.toGoogleSignInAccount();
            if (account != null && account.getEmail() != null) {
                googleAccountEmail = account.getEmail();
                getSharedPreferences(PREF,0).edit().putString("google_account_email", googleAccountEmail).apply();
            }
        } catch (Exception ignored) { }
        googleLoggedOut=false;
        getSharedPreferences(PREF,0).edit().putBoolean("oauth_connected",true).apply();
        String action=pendingAction;pendingAction="";
        if("subscriptions".equals(action)) fetchSubscriptions();
        else if("subscribe".equals(action)) performSubscribe(pendingChannelId);
        else if("signin".equals(action)) fetchSubscriptions();
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode!=AUTH_REQUEST) return;

        // Read the AuthorizationResult even when resultCode is not RESULT_OK:
        // Google may put the actual OAuth error/status into the returned Intent.
        if(data!=null){
            try{
                AuthorizationResult result=Identity.getAuthorizationClient(this)
                        .getAuthorizationResultFromIntent(data);
                acceptAuthorization(result);
            }catch(com.google.android.gms.common.api.ApiException e){
                String message=e.getStatus()==null?e.getMessage():e.getStatus().getStatusMessage();
                status("Помилка Google OAuth (код "+e.getStatusCode()+"): "+message);
            }catch(Exception e){
                status("Не вдалося завершити Google OAuth: "+e.getClass().getSimpleName()+": "+e.getMessage());
            }
        }else if(resultCode==RESULT_CANCELED){
            status("Google повернув порожню відповідь авторизації (RESULT_CANCELED). Перевір SHA-1, package name та OAuth Client ID у Google Cloud.");
        }else{
            status("Авторизація завершилася без відповіді Google. Код результату: "+resultCode);
        }
    }


    private void clearLocalGoogleSession(){
        accessToken="";
        googleAccountEmail="";
        pendingAction="";
        pendingChannelId="";
        getSharedPreferences(PREF,0).edit()
                .remove("google_account_email")
                .putBoolean("oauth_connected",false)
                .remove("subscribed_channel_ids")
                .apply();
    }

    private void disconnectGoogle(){logoutGoogle(null);}

    private void logoutGoogle(TextView accountButton){
        googleAccountEmail=getSharedPreferences(PREF,0).getString("google_account_email",googleAccountEmail);
        final String email=googleAccountEmail;
        googleLoggedOut=true;
        clearLocalGoogleSession();
        subscribedChannelIds.clear();
        getSharedPreferences(PREF,0).edit().remove("subscribed_channel_ids").putBoolean("oauth_connected",false).apply();
        if(accountButton!=null)accountButton.setText("Увійти");
        if(list!=null)list.removeAllViews();
        status("Вихід виконано. Для роботи з підписками потрібно увійти знову.");
        if(email==null||email.isEmpty()){
            Toast.makeText(this,"Локальну сесію завершено. Google не повернув email акаунта, тому відкликання дозволу не підтверджено.",Toast.LENGTH_LONG).show();
            return;
        }
        try{
            RevokeAccessRequest request=RevokeAccessRequest.builder()
                    .setAccount(new Account(email,"com.google"))
                    .setScopes(Collections.singletonList(new Scope(SCOPE_YOUTUBE)))
                    .build();
            Identity.getAuthorizationClient(this).revokeAccess(request)
                    .addOnSuccessListener(v->Toast.makeText(this,"Доступ NoShortsTube до YouTube відкликано.",Toast.LENGTH_SHORT).show())
                    .addOnFailureListener(e->Toast.makeText(this,"Локальний вихід виконано, але Google не відкликав дозвіл: "+e.getMessage(),Toast.LENGTH_LONG).show());
        }catch(Exception e){
            Toast.makeText(this,"Локальний вихід виконано, помилка відкликання дозволу: "+e.getMessage(),Toast.LENGTH_LONG).show();
        }
    }

    private void openSubscriptionsHome(){renderChannels(localChannels);}
    private void showChannelPlaylists(){
        if(currentChannelId.isEmpty())return;
        final String channelId=currentChannelId;status("Завантажую плейлисти каналу…");
        executor.execute(()->{
            try{
                JSONObject data=getJson("https://www.googleapis.com/youtube/v3/playlists?part=snippet,contentDetails&channelId="+enc(channelId)+"&maxResults=50&key="+enc(apiKey),false);
                JSONArray items=data.optJSONArray("items");ArrayList<Playlist> playlists=new ArrayList<>();
                if(items!=null)for(int i=0;i<items.length();i++){
                    JSONObject item=items.getJSONObject(i),sn=item.optJSONObject("snippet");
                    if(sn==null)continue;Playlist playlist=new Playlist();playlist.id=item.optString("id");playlist.title=sn.optString("title");
                    JSONObject thumbs=sn.optJSONObject("thumbnails"),medium=thumbs==null?null:thumbs.optJSONObject("medium");
                    playlist.thumb=medium==null?"":medium.optString("url");
                    JSONObject details=item.optJSONObject("contentDetails");playlist.count=details==null?0:details.optInt("itemCount");
                    if(!playlist.id.isEmpty())playlists.add(playlist);
                }
                handler.post(()->{
                    list.removeAllViews();TextView heading=text("Плейлисти каналу · "+playlists.size(),18,primaryText,true);heading.setPadding(dp(14),dp(12),dp(14),dp(10));list.addView(heading);
                    if(playlists.isEmpty()){status("Плейлистів не знайдено.");return;}
                    for(Playlist playlist:playlists){
                        TextView item=text("▣  "+playlist.title+"  ·  "+playlist.count+" відео",14,primaryText,true);
                        item.setPadding(dp(14),dp(12),dp(14),dp(12));item.setOnClickListener(v->requestVideos("playlist",playlist.title,playlist.id));list.addView(item);
                    }
                });
            }catch(Exception e){handler.post(()->status("Не вдалося завантажити плейлисти: "+e.getMessage()));}
        });
    }

    private void showLocalHistory(){
        ArrayList<Video> history=new ArrayList<>();
        try{
            JSONArray array=new JSONArray(getSharedPreferences(PREF,0).getString("local_watch_history","[]"));
            for(int i=0;i<array.length();i++){
                JSONObject item=array.getJSONObject(i);Video video=new Video();
                video.id=item.optString("id");video.title=item.optString("title");video.channel=item.optString("channel");
                video.thumb=item.optString("thumb");video.channelId=item.optString("channelId");
                if(!video.id.isEmpty())history.add(video);
            }
        }catch(Exception ignored){}
        currentMode="history";list.removeAllViews();
        TextView heading=text("Історія переглядів · "+history.size(),18,primaryText,true);
        heading.setPadding(dp(14),dp(12),dp(14),dp(10));list.addView(heading);
        if(history.isEmpty()){status("Історія переглядів порожня.");return;}
        for(Video video:history){
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(8),dp(12),dp(8));
            ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            row.addView(image,new LinearLayout.LayoutParams(dp(120),dp(68)));
            if(!video.thumb.isEmpty())loadImage(video.thumb,image);
            TextView title=text(video.title,14,primaryText,true);title.setPadding(dp(10),0,0,0);
            row.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            row.setOnClickListener(v->{Intent intent=new Intent(this,PlayerActivity.class);intent.putExtra("videoId",video.id);intent.putExtra("videoTitle",video.title);intent.putExtra("channelTitle",video.channel);intent.putExtra("apiKey",apiKey);startActivity(intent);});
            list.addView(row);
        }
        TextView clear=text("Очистити історію",13,0xffd32f2f,true);clear.setGravity(Gravity.CENTER);clear.setPadding(0,dp(16),0,dp(16));
        clear.setOnClickListener(v->{getSharedPreferences(PREF,0).edit().remove("local_watch_history").apply();showLocalHistory();});
        list.addView(clear);
    }

    private void loadSubscriptions(){renderChannels(localChannels);}
    private void fetchSubscriptions(){
        if(googleLoggedOut||accessToken.isEmpty()){status("Немає активної авторизації Google. Натисни «Увійти».");return;}
        status("Завантажую підписки…");executor.execute(()->{try{
            ArrayList<Channel> channels=new ArrayList<>();String pageToken="";
            do{
                String url="https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&mine=true&maxResults=50&order=unread"+(pageToken.isEmpty()?"":"&pageToken="+enc(pageToken));
                JSONObject data=getJson(url,true);JSONArray items=data.optJSONArray("items");
                if(items!=null)for(int i=0;i<items.length();i++){
                    JSONObject item=items.getJSONObject(i),sn=item.optJSONObject("snippet");if(sn==null)continue;
                    JSONObject rid=sn.optJSONObject("resourceId");if(rid==null)continue;
                    Channel c=new Channel();c.id=rid.optString("channelId");c.title=sn.optString("title");
                    JSONObject th=sn.optJSONObject("thumbnails");JSONObject medium=th==null?null:th.optJSONObject("medium");c.thumb=medium==null?"":medium.optString("url");
                    if(!c.id.isEmpty()){channels.add(c);subscribedChannelIds.add(c.id);}
                }
                pageToken=data.optString("nextPageToken","");
            }while(!pageToken.isEmpty());
            localChannels.clear();localChannels.addAll(channels);saveLocalChannels();
            subscribedChannelIds.clear();for(Channel c:channels)subscribedChannelIds.add(c.id);
            getSharedPreferences(PREF,0).edit().putStringSet("subscribed_channel_ids",new HashSet<>(subscribedChannelIds)).apply();
            refreshNewVideoCounts(channels);
            handler.post(()->renderChannels(channels));
        }catch(Exception e){handler.post(()->status("Не вдалося завантажити підписки: "+e.getMessage()));}});
    }

    private void refreshNewVideoCounts(ArrayList<Channel> channels){
        if(channels.isEmpty())return;
        try{
            StringBuilder channelIds=new StringBuilder();
            for(Channel channel:channels){if(channelIds.length()>0)channelIds.append(",");channelIds.append(enc(channel.id));}
            JSONObject channelData=getJson("https://www.googleapis.com/youtube/v3/channels?part=contentDetails&id="+channelIds+"&key="+enc(apiKey),false);
            JSONArray channelItems=channelData.optJSONArray("items");
            if(channelItems==null)return;
            HashMap<String,String> uploads=new HashMap<>();
            for(int i=0;i<channelItems.length();i++){
                JSONObject item=channelItems.getJSONObject(i),content=item.optJSONObject("contentDetails");
                JSONObject related=content==null?null:content.optJSONObject("relatedPlaylists");
                if(related!=null)uploads.put(item.optString("id"),related.optString("uploads"));
            }
            android.content.SharedPreferences prefs=getSharedPreferences(PREF,0);
            for(Channel channel:channels){
                String playlistId=uploads.get(channel.id);if(playlistId==null||playlistId.isEmpty())continue;
                JSONObject data=getJson("https://www.googleapis.com/youtube/v3/playlistItems?part=contentDetails&playlistId="+enc(playlistId)+"&maxResults=50&key="+enc(apiKey),false);
                JSONArray items=data.optJSONArray("items");if(items==null)continue;
                String key="known_uploads_"+channel.id;
                HashSet<String> known=new HashSet<>();
                try{JSONArray saved=new JSONArray(prefs.getString(key,"[]"));for(int i=0;i<saved.length();i++)known.add(saved.optString(i));}catch(Exception ignored){}
                ArrayList<String> latest=new ArrayList<>();int newlyFound=0;boolean hadBaseline=!known.isEmpty();
                for(int i=0;i<items.length();i++){
                    JSONObject item=items.getJSONObject(i),details=item.optJSONObject("contentDetails");
                    String id=details==null?"":details.optString("videoId");
                    if(id.isEmpty())continue;
                    latest.add(id);
                    if(!known.contains(id)&&hadBaseline)newlyFound++;
                }
                int previous=prefs.getInt("new_video_count_"+channel.id,0);
                JSONArray savedLatest=new JSONArray();for(String id:latest)savedLatest.put(id);
                prefs.edit().putString(key,savedLatest.toString()).putInt("new_video_count_"+channel.id,previous+newlyFound).apply();
            }
        }catch(Exception e){android.util.Log.w("NoShorts","Не вдалося перевірити нові відео",e);}
    }

    private void renderChannels(ArrayList<Channel> channels){
        currentMode="subscriptions";
        list.removeAllViews();if(channels.isEmpty()){status("Список каналів порожній. Натисни синхронізацію в налаштуваннях.");return;}
        LinearLayout tools=new LinearLayout(this);tools.setGravity(Gravity.CENTER_VERTICAL);tools.setPadding(dp(12),dp(8),dp(12),dp(8));
        TextView heading=text("Мої підписки · "+channels.size(),18,primaryText,true);tools.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        list.addView(tools);
        for(Channel c:channels){
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(14),dp(10),dp(14),dp(10));row.setBackgroundColor(surfaceBg);
            FrameLayout avatarFrame=new FrameLayout(this);
            ImageView icon=new ImageView(this);icon.setScaleType(ImageView.ScaleType.CENTER_CROP);icon.setBackground(bg(chipBg,30));
            avatarFrame.addView(icon,new FrameLayout.LayoutParams(dp(52),dp(52)));
            int newCount=getSharedPreferences(PREF,0).getInt("new_video_count_"+c.id,0);
            if(newCount>0){
                TextView badge=text(newCount>99?"99+":String.valueOf(newCount),10,Color.WHITE,true);
                badge.setGravity(Gravity.CENTER);badge.setBackground(bg(0xffe53935,20));
                FrameLayout.LayoutParams badgeParams=new FrameLayout.LayoutParams(dp(25),dp(20),Gravity.BOTTOM|Gravity.END);
                avatarFrame.addView(badge,badgeParams);
            }
            row.addView(avatarFrame,new LinearLayout.LayoutParams(dp(52),dp(52)));
            if(!c.thumb.isEmpty())loadImage(c.thumb,icon);
            TextView title=text(c.title,15,primaryText,true);title.setPadding(dp(12),0,dp(8),0);row.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            TextView remove=text("Відписатися",12,0xffd32f2f,true);remove.setPadding(dp(10),dp(8),dp(10),dp(8));remove.setBackground(bg(chipBg,16));row.addView(remove);
            row.setOnClickListener(v->{getSharedPreferences(PREF,0).edit().putInt("new_video_count_"+c.id,0).apply();loadChannel(c.id,c.title);});remove.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Відписатися?").setMessage("Скасувати підписку на канал «"+c.title+"»?").setNegativeButton("Скасувати",null).setPositiveButton("Відписатися",(d,w)->unsubscribe(c)).show());
            list.addView(row);View line=new View(this);line.setBackgroundColor(dividerColor);list.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
        }
    }

    private void unsubscribe(Channel channel){
        Iterator<Channel> iterator=localChannels.iterator();
        while(iterator.hasNext())if(iterator.next().id.equals(channel.id))iterator.remove();
        subscribedChannelIds.remove(channel.id);
        saveLocalChannels();
        getSharedPreferences(PREF,0).edit().putStringSet("subscribed_channel_ids",new HashSet<>(subscribedChannelIds)).apply();
        renderChannels(localChannels);
        Toast.makeText(this,"Канал приховано локально. На YouTube підписка не змінена; для цього потрібна синхронізація/окреме керування YouTube.",Toast.LENGTH_LONG).show();
    }

    private void requestVideos(String mode,String query,String channelId){
        currentMode=mode;currentQuery=query==null?"":query;currentChannelId=channelId==null?"":channelId;currentPage=1;nextPageToken="";
        requestVideoPage(1);
    }

    private String videoPageUrl(String mode,String query,String channelId,String pageToken)throws Exception{
        String base;
        if(mode.equals("popular")){
            base="https://www.googleapis.com/youtube/v3/videos?part=snippet,contentDetails,statistics&chart=mostPopular&regionCode=PL&maxResults=50"+(selectedCategoryId==null?"":"&videoCategoryId="+enc(selectedCategoryId))+"&key="+enc(apiKey);
        }else if(mode.equals("channel")){
            if(uploadsPlaylistId.isEmpty()){
                JSONObject channelData=getJson("https://www.googleapis.com/youtube/v3/channels?part=contentDetails&id="+enc(channelId)+"&key="+enc(apiKey),false);
                JSONArray channelItems=channelData.optJSONArray("items");
                if(channelItems==null||channelItems.length()==0)throw new IOException("Не вдалося знайти канал.");
                JSONObject content=channelItems.getJSONObject(0).optJSONObject("contentDetails");
                JSONObject related=content==null?null:content.optJSONObject("relatedPlaylists");
                uploadsPlaylistId=related==null?"":related.optString("uploads","");
                if(uploadsPlaylistId.isEmpty())throw new IOException("YouTube не повернув плейлист завантажень каналу.");
            }
            base="https://www.googleapis.com/youtube/v3/playlistItems?part=snippet,contentDetails&playlistId="+enc(uploadsPlaylistId)+"&maxResults=10&key="+enc(apiKey);
        }else if(mode.equals("playlist")){
            base="https://www.googleapis.com/youtube/v3/playlistItems?part=snippet,contentDetails&playlistId="+enc(channelId)+"&maxResults=10&key="+enc(apiKey);
        }else{
            base="https://www.googleapis.com/youtube/v3/search?part=snippet&type=video,playlist&maxResults=10&q="+enc(query)+"&key="+enc(apiKey);
        }
        return base+(pageToken==null||pageToken.isEmpty()?"":"&pageToken="+enc(pageToken));
    }

    private void requestVideoPage(int targetPage){
        if(apiKey.isEmpty()){showSetup();return;}
        if(targetPage<1){return;}
        if("popular".equals(currentMode)&&popularFeedLoaded){
            int start=(targetPage-1)*10;
            if(start>=popularFeed.size()){status("Більше відео немає. Натисни ⟳, щоб оновити стрічку.");return;}
            currentPage=targetPage;nextPageToken=start+10<popularFeed.size()?"local-more":"";renderPageSlice();return;
        }
        status("Завантаження сторінки "+targetPage+"…");
        final String mode=currentMode,query=currentQuery,channelId=currentChannelId;
        executor.execute(()->{try{
            if("popular".equals(mode)){
                ArrayList<ArrayList<Video>> chartLists=new ArrayList<>();HashSet<String> seen=new HashSet<>();
                String[] chartCategories=selectedCategoryId==null?new String[]{"10","20","1"}:new String[]{selectedCategoryId};
                for(String categoryId:chartCategories){
                    ArrayList<Video> categoryVideos=new ArrayList<>();
                    String chartUrl="https://www.googleapis.com/youtube/v3/videos?part=snippet,contentDetails,statistics&chart=mostPopular&regionCode=PL&videoCategoryId="+categoryId+"&maxResults=50&key="+enc(apiKey);
                    JSONObject chart=getJson(chartUrl,false);JSONArray chartItems=chart.optJSONArray("items");
                    if(chartItems==null)continue;
                    for(int i=0;i<chartItems.length();i++){
                        JSONObject item=chartItems.getJSONObject(i);String id=item.optString("id");
                        if(id.isEmpty()||!seen.add(id))continue;
                        JSONObject sn=item.optJSONObject("snippet"),cd=item.optJSONObject("contentDetails");
                        Video v=new Video();v.id=id;v.title=sn==null?"":sn.optString("title");v.description=sn==null?"":sn.optString("description");v.channel=sn==null?"":sn.optString("channelTitle");v.channelId=sn==null?"":sn.optString("channelId");
                        JSONObject th=sn==null?null:sn.optJSONObject("thumbnails"),medium=th==null?null:th.optJSONObject("medium");v.thumb=medium==null?"":medium.optString("url");v.duration=cd==null?0:durationSeconds(cd.optString("duration"));
                        boolean shortByTime=maxShortSeconds>0&&v.duration>0&&v.duration<=maxShortSeconds;String desc=(v.title+" "+v.description).toLowerCase(Locale.ROOT);boolean shortByTag=filterHashtag&&(desc.contains("#shorts")||desc.contains("#short"));
                        if(!shortByTime&&!shortByTag)categoryVideos.add(v);
                    }
                    chartLists.add(categoryVideos);
                }
                ArrayList<Video> mixed=new ArrayList<>();
                int maxInCategory=0;for(ArrayList<Video> categoryVideos:chartLists)maxInCategory=Math.max(maxInCategory,categoryVideos.size());
                for(int index=0;index<maxInCategory;index++)for(ArrayList<Video> categoryVideos:chartLists)if(index<categoryVideos.size())mixed.add(categoryVideos.get(index));
                final ArrayList<Video> homeResults=mixed;
                handler.post(()->{currentPage=1;popularFeed.clear();popularFeed.addAll(homeResults);popularFeedLoaded=true;totalPages=Math.max(1,(popularFeed.size()+9)/10);if(popularFeed.isEmpty())status("YouTube не повернув достатньо довгих популярних відео. Спробуй зменшити фільтр тривалості в налаштуваннях.");else renderPageSlice();});
                return;
            }
            String token="",next="";JSONObject data=null;
            for(int p=1;p<=targetPage;p++){
                data=getJson(videoPageUrl(mode,query,channelId,token),false);
                next=data.optString("nextPageToken","");
                if(p<targetPage){if(next.isEmpty())throw new IOException("Сторінки "+targetPage+" не існує.");token=next;}
            }
            JSONArray raw=data==null?null:data.optJSONArray("items");ArrayList<Video> vids=new ArrayList<>();if("search".equals(mode))searchPlaylists.clear();StringBuilder ids=new StringBuilder();
            if(raw!=null)for(int i=0;i<raw.length();i++){
                JSONObject x=raw.getJSONObject(i),idObj=x.optJSONObject("id");JSONObject sn0=x.optJSONObject("snippet");JSONObject rid0=sn0==null?null:sn0.optJSONObject("resourceId");
                if("search".equals(mode)&&idObj!=null&&!idObj.optString("playlistId").isEmpty()){
                    Playlist playlist=new Playlist();playlist.id=idObj.optString("playlistId");playlist.title=sn0==null?"Плейлист":sn0.optString("title");
                    JSONObject thumbs=sn0==null?null:sn0.optJSONObject("thumbnails"),medium=thumbs==null?null:thumbs.optJSONObject("medium");
                    playlist.thumb=medium==null?"":medium.optString("url");searchPlaylists.add(playlist);continue;
                }
                String id=mode.equals("popular")?x.optString("id"):(mode.equals("channel")||mode.equals("playlist"))?(rid0==null?"":rid0.optString("videoId")):idObj==null?"":idObj.optString("videoId");
                if(id.isEmpty())continue;ids.append(ids.length()==0?"":",").append(id);
                Video v=new Video();v.id=id;JSONObject sn=x.optJSONObject("snippet");v.title=sn==null?"":sn.optString("title");v.description=sn==null?"":sn.optString("description");v.channel=sn==null?"":sn.optString("channelTitle");v.channelId=sn==null?"":sn.optString("channelId");
                JSONObject th=sn==null?null:sn.optJSONObject("thumbnails");JSONObject medium=th==null?null:th.optJSONObject("medium");v.thumb=medium==null?"":medium.optString("url");
                if(mode.equals("popular")){JSONObject cd=x.optJSONObject("contentDetails");v.duration=cd==null?0:durationSeconds(cd.optString("duration"));}
                vids.add(v);
            }
            if(!vids.isEmpty()&&!mode.equals("popular")){
                JSONObject details=getJson("https://www.googleapis.com/youtube/v3/videos?part=contentDetails&id="+enc(ids.toString())+"&key="+enc(apiKey),false);
                JSONArray arr=details.optJSONArray("items");HashMap<String,Integer> durations=new HashMap<>();
                if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject x=arr.getJSONObject(i),cd=x.optJSONObject("contentDetails");durations.put(x.optString("id"),cd==null?0:durationSeconds(cd.optString("duration")));}
                for(Video v:vids){Integer duration=durations.get(v.id);v.duration=duration==null?0:duration;}
            }
            Iterator<Video> it=vids.iterator();while(it.hasNext()){Video v=it.next();boolean shortByTime=maxShortSeconds>0&&v.duration>0&&v.duration<=maxShortSeconds;String desc=(v.title+" "+v.description).toLowerCase(Locale.ROOT);boolean shortByTag=filterHashtag&&(desc.contains("#shorts")||desc.contains("#short"));if(shortByTime||shortByTag)it.remove();}
            JSONObject pageInfo=data==null?null:data.optJSONObject("pageInfo");
            final int resolvedTotalPages=pageInfo==null?Math.max(targetPage,next.isEmpty()?targetPage:targetPage+1):(int)Math.max(1,Math.ceil(pageInfo.optInt("totalResults",10)/10.0));
            final String nextToken=next;final ArrayList<Video> result=vids;
            handler.post(()->{
                currentPage=targetPage;nextPageToken=nextToken;
                if("popular".equals(mode)){
                    popularFeed.clear();popularFeed.addAll(result);popularFeedLoaded=true;totalPages=Math.max(1,(popularFeed.size()+9)/10);
                    if(popularFeed.isEmpty())status("YouTube не повернув достатньо довгих популярних відео для цієї категорії. Спробуй «Головна» або зміни фільтр тривалості.");
                    else renderPageSlice();
                }else {totalPages=resolvedTotalPages;render(result);}
            });
        }catch(Exception e){String message=videoRequestErrorMessage(e);handler.post(()->status(message));}});
    }

    private String videoRequestErrorMessage(Exception error){
        String details=error==null?"":String.valueOf(error.getMessage());
        String lower=details.toLowerCase(Locale.ROOT);
        if(lower.contains("http 429")||lower.contains("quotaexceeded")||
                lower.contains("rate_limit_exceeded")||lower.contains("search queries per day")||
                lower.contains("defaultsearchlistperdayperproject")){
            return "Ліміт пошукових запитів YouTube API на сьогодні вичерпано (100 запитів/день).\n\nБляха, розходимось до оновлення ліміту. Пошук і схожі відео поки відпочивають.";
        }
        return "Не вдалося завантажити сторінку "+currentPage+".\n\n"+details;
    }

    private void renderPageSlice(){
        int start=(currentPage-1)*10,end=Math.min(start+10,popularFeed.size());
        ArrayList<Video> page=new ArrayList<>();
        for(int i=start;i<end;i++)page.add(popularFeed.get(i));
        nextPageToken=end<popularFeed.size()?"local-more":"";
        render(page);
    }

    private void renderPageControls(){
        LinearLayout pager=new LinearLayout(this);pager.setOrientation(LinearLayout.VERTICAL);pager.setPadding(dp(14),dp(14),dp(14),dp(18));pager.setBackgroundColor(surfaceBg);

        LinearLayout buttons=new LinearLayout(this);buttons.setGravity(Gravity.CENTER);pager.addView(buttons);
        TextView previous=text("← Попередня",13,primaryText,true);previous.setPadding(dp(12),dp(10),dp(12),dp(10));previous.setBackground(bg(chipBg,18));previous.setOnClickListener(v->{if(currentPage>1)requestVideoPage(currentPage-1);});
        TextView next=text("Наступна →",13,primaryText,true);next.setPadding(dp(12),dp(10),dp(12),dp(10));next.setBackground(bg(chipBg,18));next.setOnClickListener(v->{if(!nextPageToken.isEmpty())requestVideoPage(currentPage+1);});
        buttons.addView(previous,new LinearLayout.LayoutParams(0,-2,1));buttons.addView(next,new LinearLayout.LayoutParams(0,-2,1));previous.setEnabled(currentPage>1);next.setEnabled(!nextPageToken.isEmpty());previous.setAlpha(currentPage>1?1f:.4f);next.setAlpha(!nextPageToken.isEmpty()?1f:.4f);
        LinearLayout jump=new LinearLayout(this);jump.setGravity(Gravity.CENTER_VERTICAL);jump.setPadding(0,dp(10),0,0);EditText pageInput=new EditText(this);pageInput.setSingleLine(true);pageInput.setInputType(2);pageInput.setHint("Номер сторінки");pageInput.setTextColor(primaryText);pageInput.setHintTextColor(secondaryText);pageInput.setBackground(bg(inputBg,12));jump.addView(pageInput,new LinearLayout.LayoutParams(0,dp(44),1));
        TextView go=text("Перейти",13,0xffd32f2f,true);go.setGravity(Gravity.CENTER);go.setPadding(dp(14),0,dp(14),0);jump.addView(go,new LinearLayout.LayoutParams(-2,dp(44)));go.setOnClickListener(v->{try{int page=Integer.parseInt(pageInput.getText().toString().trim());if(page>0&&page<=100)requestVideoPage(page);else status("Вкажи номер сторінки від 1 до 100.");}catch(Exception e){status("Вкажи коректний номер сторінки.");}});pager.addView(jump);
        TextView current=text("Сторінка "+currentPage+" із "+Math.max(totalPages,currentPage),13,secondaryText,true);current.setGravity(Gravity.CENTER);current.setPadding(0,dp(10),0,0);pager.addView(current);list.addView(pager);
    }

    private void subscribe(String channelId,String channelTitle){
        if(channelId==null||channelId.isEmpty())return;
        if(subscribedChannelIds.contains(channelId)){status("Канал уже є у твоєму локальному списку.");return;}
        Channel c=new Channel();c.id=channelId;c.title=channelTitle==null||channelTitle.isEmpty()?channelId:channelTitle;
        localChannels.add(c);subscribedChannelIds.add(channelId);saveLocalChannels();
        getSharedPreferences(PREF,0).edit().putStringSet("subscribed_channel_ids",new HashSet<>(subscribedChannelIds)).apply();
        Toast.makeText(this,"Канал додано локально. Підписка на YouTube не оформлювалася.",Toast.LENGTH_LONG).show();
    }
    private void performSubscribe(String channelId){if(googleLoggedOut||accessToken.isEmpty()){status("Немає активної авторизації Google. Увійди знову.");return;}executor.execute(()->{try{
        boolean alreadySubscribed=subscribedChannelIds.contains(channelId);String pageToken="";
        while(!alreadySubscribed){
            String checkUrl="https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&mine=true&maxResults=50"+(pageToken.isEmpty()?"":"&pageToken="+enc(pageToken));
            JSONObject existing=getJson(checkUrl,true);JSONArray existingItems=existing.optJSONArray("items");
            if(existingItems!=null)for(int i=0;i<existingItems.length();i++){
                JSONObject sn=existingItems.getJSONObject(i).optJSONObject("snippet"),rid=sn==null?null:sn.optJSONObject("resourceId");
                if(rid!=null&&channelId.equals(rid.optString("channelId"))){alreadySubscribed=true;break;}
            }
            if(alreadySubscribed)break;pageToken=existing.optString("nextPageToken","");
            if(pageToken.isEmpty())break;
        }
        if(alreadySubscribed){
            subscribedChannelIds.add(channelId);getSharedPreferences(PREF,0).edit().putStringSet("subscribed_channel_ids",new HashSet<>(subscribedChannelIds)).apply();
            handler.post(()->{Toast.makeText(this,"Ти вже підписаний на цей канал.",Toast.LENGTH_SHORT).show();requestVideoPage(currentPage);});return;
        }
        URL url=new URL("https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&key="+enc(apiKey));HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setRequestProperty("Authorization","Bearer "+accessToken);c.setRequestProperty("Content-Type","application/json; charset=UTF-8");
        JSONObject body=new JSONObject();JSONObject snippet=new JSONObject();JSONObject resource=new JSONObject();resource.put("kind","youtube#channel");resource.put("channelId",channelId);snippet.put("resourceId",resource);body.put("snippet",snippet);
        try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}
        int code=c.getResponseCode();InputStream stream=code>=200&&code<300?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();if(stream!=null){byte[] buf=new byte[4096];int n;while((n=stream.read(buf))>0)out.write(buf,0,n);}String response=out.toString("UTF-8");c.disconnect();
        if(code>=200&&code<300){subscribedChannelIds.add(channelId);getSharedPreferences(PREF,0).edit().putStringSet("subscribed_channel_ids",new HashSet<>(subscribedChannelIds)).apply();handler.post(()->{Toast.makeText(this,"Підписку оформлено.",Toast.LENGTH_SHORT).show();requestVideoPage(currentPage);});}
        else handler.post(()->status("YouTube не дозволив оформити підписку (HTTP "+code+"): "+response));
    }catch(Exception e){handler.post(()->status("Помилка підписки: "+e.getMessage()));}});}

    private JSONObject getJson(String url,boolean authorized)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setConnectTimeout(15000);c.setReadTimeout(20000);if(authorized&&!accessToken.isEmpty())c.setRequestProperty("Authorization","Bearer "+accessToken);
        int code=c.getResponseCode();InputStream stream=code>=200&&code<300?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();try{if(stream!=null){byte[] b=new byte[8192];int n;while((n=stream.read(b))>0)out.write(b,0,n);}String body=out.toString("UTF-8");if(code<200||code>=300)throw new IOException("HTTP "+code+": "+body);return new JSONObject(body);}finally{c.disconnect();}
    }
    private String enc(String s)throws Exception{return java.net.URLEncoder.encode(s,"UTF-8");}
    private int durationSeconds(String iso){try{java.util.regex.Matcher m=java.util.regex.Pattern.compile("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matcher(iso);if(!m.matches())return 0;return Integer.parseInt(m.group(1)==null?"0":m.group(1))*3600+Integer.parseInt(m.group(2)==null?"0":m.group(2))*60+Integer.parseInt(m.group(3)==null?"0":m.group(3));}catch(Exception e){return 0;}}

    private String formatDuration(int seconds){
        if(seconds<=0)return "--:--";
        int h=seconds/3600,m=(seconds%3600)/60,s=seconds%60;
        return h>0?String.format(Locale.ROOT,"%d:%02d:%02d",h,m,s):String.format(Locale.ROOT,"%d:%02d",m,s);
    }

    private void render(ArrayList<Video> videos){
        list.removeAllViews();
        if("channel".equals(currentMode)){
            LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER);
            TextView reset=text("↻ Відео",14,primaryText,true);reset.setPadding(dp(12),dp(10),dp(12),dp(10));
            reset.setOnClickListener(v->{uploadsPlaylistId="";requestVideos("channel",currentQuery,currentChannelId);});
            TextView playlists=text("Плейлисти каналу",14,primaryText,true);playlists.setPadding(dp(12),dp(10),dp(12),dp(10));
            playlists.setOnClickListener(v->showChannelPlaylists());actions.addView(reset);actions.addView(playlists);list.addView(actions);
        }
        if("search".equals(currentMode)&&!searchPlaylists.isEmpty()){
            TextView heading=text("Плейлисти в результатах пошуку",17,primaryText,true);heading.setPadding(dp(14),dp(12),dp(14),dp(6));list.addView(heading);
            for(Playlist playlist:searchPlaylists){
                TextView item=text("▣  "+playlist.title,14,primaryText,true);item.setPadding(dp(14),dp(10),dp(14),dp(10));
                item.setOnClickListener(v->requestVideos("playlist",playlist.title,playlist.id));list.addView(item);
            }
        }
        if("playlist".equals(currentMode)){
            TextView heading=text("Плейлист: "+currentQuery,16,primaryText,true);heading.setPadding(dp(14),dp(10),dp(14),dp(10));list.addView(heading);
        }
        if(videos.isEmpty()){
            if(!("search".equals(currentMode)&&!searchPlaylists.isEmpty()))status("Відео не знайдено або всі результати відфільтровано. Перевір фільтр тривалості та #Shorts у налаштуваннях.");
            renderPageControls();return;
        }
        for(Video v:videos){
            LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setBackgroundColor(surfaceBg);card.setPadding(dp(12),dp(8),dp(12),dp(14));
            FrameLayout thumbFrame=new FrameLayout(this);thumbFrame.setBackground(bg(chipBg,12));
            ImageView image=new ImageView(this);image.setBackground(bg(chipBg,12));image.setScaleType(ImageView.ScaleType.CENTER_CROP);thumbFrame.addView(image,new FrameLayout.LayoutParams(-1,-1));
            TextView duration=text(formatDuration(v.duration),12,Color.WHITE,true);duration.setPadding(dp(6),dp(3),dp(6),dp(3));duration.setBackground(bg(0xdd000000,5));
            FrameLayout.LayoutParams durationLp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);durationLp.setMargins(0,0,dp(7),dp(7));thumbFrame.addView(duration,durationLp);
            card.addView(thumbFrame,new LinearLayout.LayoutParams(-1,dp(195)));if(!v.thumb.isEmpty())loadImage(v.thumb,image);
            TextView title=text(v.title,16,primaryText,true);title.setMaxLines(2);title.setPadding(0,dp(8),0,dp(3));card.addView(title);
            TextView channel=text(v.channel,13,secondaryText,false);card.addView(channel);
            LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);
            TextView watch=text("Дивитися",13,primaryText,true);watch.setPadding(dp(12),dp(8),dp(16),dp(8));actions.addView(watch);
            TextView sub=null;if(!subscribedChannelIds.contains(v.channelId)){sub=text("Підписатися",13,0xffd32f2f,true);sub.setPadding(dp(12),dp(8),dp(12),dp(8));actions.addView(sub);}card.addView(actions);
            View.OnClickListener play=view->{Intent i=new Intent(this,PlayerActivity.class);i.putExtra("videoId",v.id);i.putExtra("videoTitle",v.title);i.putExtra("channelTitle",v.channel);i.putExtra("thumb",v.thumb);i.putExtra("channelId",v.channelId);i.putExtra("apiKey",apiKey);startActivity(i);};
            thumbFrame.setOnClickListener(play);title.setOnClickListener(play);watch.setOnClickListener(play);
            if(sub!=null){
                final TextView subscribeButton=sub;
                subscribeButton.setOnClickListener(view->{subscribe(v.channelId,v.channel);subscribeButton.setVisibility(View.GONE);});
            }
            list.addView(card);View line=new View(this);line.setBackgroundColor(dividerColor);list.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
        }
        renderPageControls();
    }
    private void filterLocalChannels(String query){
        String q=query==null?"":query.trim().toLowerCase(Locale.ROOT);ArrayList<Channel> filtered=new ArrayList<>();
        for(Channel c:localChannels)if(q.isEmpty()||c.title.toLowerCase(Locale.ROOT).contains(q))filtered.add(c);
        renderChannels(filtered);
    }
    private void saveLocalChannels(){try{JSONArray a=new JSONArray();for(Channel c:localChannels){JSONObject o=new JSONObject();o.put("id",c.id);o.put("title",c.title);o.put("thumb",c.thumb==null?"":c.thumb);a.put(o);}getSharedPreferences(PREF,0).edit().putString("local_channels",a.toString()).apply();}catch(Exception ignored){}}
    private void loadLocalChannels(){try{JSONArray a=new JSONArray(getSharedPreferences(PREF,0).getString("local_channels","[]"));for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(i);Channel c=new Channel();c.id=o.optString("id");c.title=o.optString("title");c.thumb=o.optString("thumb");if(!c.id.isEmpty())localChannels.add(c);}}catch(Exception ignored){}}
    @Override public void onBackPressed(){
        if(!"subscriptions".equals(currentMode)){renderChannels(localChannels);return;}
        super.onBackPressed();
    }
    private void loadImage(String url,ImageView view){executor.execute(()->{try{HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setConnectTimeout(10000);Bitmap b=android.graphics.BitmapFactory.decodeStream(c.getInputStream());c.disconnect();handler.post(()->view.setImageBitmap(b));}catch(Exception ignored){}});}
    static class Video{String id,title,description,channel,channelId,thumb;int duration;}
    static class Playlist{String id,title,thumb;int count;}
    static class Channel{String id,title,thumb;}
}
