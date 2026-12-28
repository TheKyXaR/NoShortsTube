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
    private EditText searchBox;
    private String apiKey="", accessToken="", pendingAction="", googleAccountEmail="";
    private String pendingChannelId="";
    private int maxShortSeconds=180;
    private boolean filterHashtag=true;
    private boolean darkTheme=false;
    private String selectedCategoryId=null;
    private int pageBg, surfaceBg, primaryText, secondaryText, dividerColor, chipBg, inputBg, navBg;
    private static final String[][] VIDEO_CATEGORIES = {
        {"Головна", ""},
        {"Музика", "10"},
        {"Ігри", "20"},
        {"Технології", "28"}
    };
    private ExecutorService executor=Executors.newFixedThreadPool(3);
    private Handler handler=new Handler(Looper.getMainLooper());

    @Override public void onCreate(Bundle b){
        darkTheme=getSharedPreferences(PREF,0).getBoolean("dark_theme",false);
        setTheme(darkTheme?R.style.AppThemeDark:R.style.AppTheme);
        super.onCreate(b);
        applyPalette();
        apiKey=getSharedPreferences(PREF,0).getString(KEY,"");
        maxShortSeconds=getSharedPreferences(PREF,0).getInt("max_short_seconds",180);
        filterHashtag=getSharedPreferences(PREF,0).getBoolean("filter_hashtag",true);
        build();
        if(apiKey.isEmpty()) showSetup(); else loadPopular();
    }

    private void applyPalette(){
        pageBg=darkTheme?0xff121212:0xffffffff;
        surfaceBg=darkTheme?0xff1e1e1e:0xffffffff;
        primaryText=darkTheme?0xfff2f2f2:0xff171717;
        secondaryText=darkTheme?0xffb0b0b0:0xff666666;
        dividerColor=darkTheme?0xff303030:0xffe5e5e5;
        chipBg=darkTheme?0xff303030:0xffeeeeee;
        inputBg=darkTheme?0xff292929:0xfff1f1f1;
        navBg=darkTheme?0xff1b1b1b:0xfffafafa;
    }
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}

    private void build(){
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(pageBg);setContentView(root);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(dp(16),dp(10),dp(12),dp(10));bar.setBackgroundColor(surfaceBg);
        TextView logo=text("▶ NoShorts",22,0xffd32f2f,true);bar.addView(logo,new LinearLayout.LayoutParams(0,dp(42),1));
        TextView account=text(getSharedPreferences(PREF,0).getBoolean("oauth_connected",false)?"Google ✓":"Увійти",14,primaryText,true);account.setGravity(Gravity.CENTER);account.setOnClickListener(v->authorize("signin"));bar.addView(account,new LinearLayout.LayoutParams(dp(76),dp(42)));
        TextView settings=text("⚙",25,primaryText,true);settings.setGravity(Gravity.CENTER);settings.setOnClickListener(v->showSetup());bar.addView(settings,new LinearLayout.LayoutParams(dp(42),dp(42)));root.addView(bar);
        LinearLayout search=new LinearLayout(this);search.setPadding(dp(12),dp(5),dp(12),dp(10));search.setGravity(Gravity.CENTER_VERTICAL);search.setBackgroundColor(surfaceBg);
        searchBox=new EditText(this);searchBox.setSingleLine(true);searchBox.setTextSize(15);searchBox.setTextColor(primaryText);searchBox.setHintTextColor(secondaryText);searchBox.setHint("Пошук на YouTube");searchBox.setPadding(dp(14),0,dp(10),0);searchBox.setBackground(bg(inputBg,24));search.addView(searchBox,new LinearLayout.LayoutParams(0,dp(44),1));
        TextView go=text("⌕",28,primaryText,true);go.setGravity(Gravity.CENTER);go.setOnClickListener(v->search());search.addView(go,new LinearLayout.LayoutParams(dp(48),dp(44)));searchBox.setOnEditorActionListener((v,a,e)->{search();return true;});root.addView(search);
        HorizontalScrollView hsv=new HorizontalScrollView(this);hsv.setHorizontalScrollBarEnabled(false);hsv.setBackgroundColor(surfaceBg);LinearLayout chips=new LinearLayout(this);chips.setPadding(dp(12),0,dp(12),dp(10));
        for(String[] category:VIDEO_CATEGORIES){String id=category[1];addChip(chips,category[0],()->loadPopular(id.isEmpty()?null:id));}
        hsv.addView(chips);root.addView(hsv);
        ScrollView sv=new ScrollView(this);sv.setFillViewport(true);list=new LinearLayout(this);list.setOrientation(1);list.setBackgroundColor(pageBg);list.setPadding(0,dp(4),0,dp(24));sv.addView(list);root.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav=new LinearLayout(this);nav.setGravity(Gravity.CENTER);nav.setPadding(dp(8),dp(8),dp(8),dp(8));nav.setBackgroundColor(navBg);
        addNav(nav,"⌂","Стрічка",()->loadPopular());
        addNav(nav,"▣","Підписки",()->loadSubscriptions());
        addNav(nav,"⚙","Налаштування",()->showSetup());
        root.addView(nav);
    }

    private void addChip(LinearLayout p,String label,Runnable r){
        TextView t=text(label,14,primaryText,true);t.setPadding(dp(16),dp(9),dp(16),dp(9));t.setBackground(bg(chipBg,18));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,0,dp(8),0);p.addView(t,lp);t.setOnClickListener(v->r.run());
    }
    private void addNav(LinearLayout p,String icon,String label,Runnable r){
        LinearLayout item=new LinearLayout(this);item.setOrientation(1);item.setGravity(Gravity.CENTER);
        TextView a=text(icon,21,primaryText,true);TextView b=text(label,11,secondaryText,false);item.addView(a);item.addView(b);
        p.addView(item,new LinearLayout.LayoutParams(0,-2,1));item.setOnClickListener(v->r.run());
    }

    private void showSetup(){
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(20),dp(18),dp(20),dp(18));box.setBackgroundColor(surfaceBg);
        TextView heading=text("Налаштування NoShorts",20,primaryText,true);box.addView(heading);
        Switch themeSwitch=new Switch(this);themeSwitch.setText("Темна тема");themeSwitch.setTextColor(primaryText);themeSwitch.setChecked(darkTheme);box.addView(themeSwitch);
        box.addView(text("YouTube Data API v3 key",14,secondaryText,false));EditText key=new EditText(this);key.setSingleLine(true);key.setTextColor(primaryText);key.setHintTextColor(secondaryText);key.setHint("API key");key.setText(apiKey);box.addView(key);
        box.addView(text("Максимальна тривалість відео, яке приховувати (секунди). 0 — вимкнути фільтр за тривалістю.",13,secondaryText,false));EditText seconds=new EditText(this);seconds.setTextColor(primaryText);seconds.setInputType(2);seconds.setSingleLine(true);seconds.setText(String.valueOf(maxShortSeconds));box.addView(seconds);
        CheckBox hashtag=new CheckBox(this);hashtag.setTextColor(primaryText);hashtag.setText("Приховувати відео з #shorts у назві або описі");hashtag.setChecked(filterHashtag);box.addView(hashtag);
        box.addView(text("Примітка: API не повертає достовірний прапорець Shorts або орієнтацію відео. Фільтр є евристичним.",12,secondaryText,false));
        new AlertDialog.Builder(this).setView(box).setPositiveButton("Зберегти",(d,w)->{
            apiKey=key.getText().toString().trim();try{maxShortSeconds=Math.max(0,Math.min(3600,Integer.parseInt(seconds.getText().toString().trim())));}catch(Exception e){maxShortSeconds=180;}
            filterHashtag=hashtag.isChecked();boolean newDark=themeSwitch.isChecked();
            getSharedPreferences(PREF,0).edit().putString(KEY,apiKey).putInt("max_short_seconds",maxShortSeconds).putBoolean("filter_hashtag",filterHashtag).putBoolean("dark_theme",newDark).apply();
            if(newDark!=darkTheme){recreate();return;}
            if(!apiKey.isEmpty())loadPopular();
        }).setNeutralButton("Від'єднати Google",(d,w)->disconnectGoogle()).setNegativeButton("Скасувати",null).show();
    }

    private void search(){String q=searchBox.getText().toString().trim();if(!q.isEmpty()){((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(searchBox.getWindowToken(),0);searchFor(q);}}
    private void searchFor(String q){requestVideos("search",q,null);}
    private void loadPopular(){loadPopular(null);}
    private void loadPopular(String categoryId){selectedCategoryId=categoryId;requestVideos("popular","",null);}
    private void loadChannel(String channelId,String title){requestVideos("channel",title,channelId);}
    private void status(String s){list.removeAllViews();TextView t=text(s,15,secondaryText,false);t.setPadding(dp(18),dp(25),dp(18),dp(25));list.addView(t);}
    
    private void authorize(String action){
        if(apiKey.isEmpty()){showSetup();return;}
        pendingAction=action;
        AuthorizationRequest request=AuthorizationRequest.builder().setRequestedScopes(Collections.singletonList(new Scope(SCOPE_YOUTUBE))).build();
        Identity.getAuthorizationClient(this).authorize(request).addOnSuccessListener(result->{
            if(result.hasResolution()){
                try{startIntentSenderForResult(result.getPendingIntent().getIntentSender(),AUTH_REQUEST,null,0,0,0);}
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
        getSharedPreferences(PREF,0).edit().putBoolean("oauth_connected",true).apply();
        String action=pendingAction;pendingAction="";
        if("subscriptions".equals(action)) fetchSubscriptions();
        else if("subscribe".equals(action)) performSubscribe(pendingChannelId);
        else if("signin".equals(action)) status("Google-акаунт авторизовано. Відкрий «Підписки», щоб завантажити свої канали.");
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


    private void disconnectGoogle(){
        googleAccountEmail = getSharedPreferences(PREF,0).getString("google_account_email", googleAccountEmail);
        if (googleAccountEmail == null || googleAccountEmail.isEmpty()) {
            clearLocalGoogleSession();
            status("Локальне підключення Google від'єднано. Щоб відкликати дозвіл повністю, увійди знову та повтори від'єднання.");
            return;
        }
        RevokeAccessRequest request=RevokeAccessRequest.builder()
                .setAccount(new Account(googleAccountEmail, "com.google"))
                .setScopes(Collections.singletonList(new Scope(SCOPE_YOUTUBE)))
                .build();
        Identity.getAuthorizationClient(this).revokeAccess(request).addOnSuccessListener(v->{
            clearLocalGoogleSession();
            status("Доступ Google відкликано, акаунт від'єднано від NoShorts.");
        }).addOnFailureListener(e->status("Не вдалося відкликати доступ Google: "+e.getMessage()));
    }

    private void clearLocalGoogleSession(){
        accessToken="";
        googleAccountEmail="";
        getSharedPreferences(PREF,0).edit()
                .putBoolean("oauth_connected",false)
                .remove("google_account_email")
                .apply();
    }

    private void loadSubscriptions(){status("Підключення до Google / YouTube…");authorize("subscriptions");}
    private void fetchSubscriptions(){
        status("Завантажую підписки…");executor.execute(()->{try{
            JSONObject data=getJson("https://www.googleapis.com/youtube/v3/subscriptions?part=snippet,contentDetails&mine=true&maxResults=50&order=unread",true);
            JSONArray items=data.optJSONArray("items");ArrayList<Channel> channels=new ArrayList<>();
            if(items!=null)for(int i=0;i<items.length();i++){JSONObject sn=items.getJSONObject(i).optJSONObject("snippet");if(sn==null)continue;JSONObject rid=sn.optJSONObject("resourceId");if(rid==null)continue;Channel c=new Channel();c.id=rid.optString("channelId");c.title=sn.optString("title");JSONObject th=sn.optJSONObject("thumbnails");JSONObject medium=th==null?null:th.optJSONObject("medium");c.thumb=medium==null?"":medium.optString("url");if(!c.id.isEmpty())channels.add(c);}
            handler.post(()->renderChannels(channels));
        }catch(Exception e){handler.post(()->status("Не вдалося завантажити підписки: "+e.getMessage()));}});
    }

    private void renderChannels(ArrayList<Channel> channels){
        list.removeAllViews();if(channels.isEmpty()){status("Підписок не знайдено або YouTube не повернув список.");return;}
        TextView heading=text("Мої підписки · "+channels.size(),18,primaryText,true);heading.setPadding(dp(16),dp(12),dp(16),dp(12));list.addView(heading);
        for(Channel c:channels){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(14),dp(10),dp(14),dp(10));
            row.setBackgroundColor(surfaceBg);
            ImageView icon=new ImageView(this);icon.setScaleType(ImageView.ScaleType.CENTER_CROP);icon.setBackground(bg(chipBg,30));row.addView(icon,new LinearLayout.LayoutParams(dp(52),dp(52)));if(!c.thumb.isEmpty())loadImage(c.thumb,icon);
            TextView title=text(c.title,15,primaryText,true);title.setPadding(dp(12),0,0,0);row.addView(title,new LinearLayout.LayoutParams(0,-2,1));row.setOnClickListener(v->loadChannel(c.id,c.title));list.addView(row);View line=new View(this);line.setBackgroundColor(dividerColor);list.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
        }
    }

    private void requestVideos(String mode,String query,String channelId){
        if(apiKey.isEmpty()){showSetup();return;}status("Завантаження відео…");
        final String categoryIdForRequest=selectedCategoryId;
        executor.execute(()->{try{
            String first;
            if(mode.equals("popular")) first="https://www.googleapis.com/youtube/v3/videos?part=snippet,contentDetails,statistics&chart=mostPopular&regionCode=PL&maxResults=30"+(categoryIdForRequest==null?"":"&videoCategoryId="+enc(categoryIdForRequest))+"&key="+enc(apiKey);
            else if(mode.equals("channel")) first="https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&order=date&channelId="+enc(channelId)+"&maxResults=25&key="+enc(apiKey);
            else first="https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=25&q="+enc(query)+"&key="+enc(apiKey);
            JSONObject data=getJson(first,false);JSONArray raw=data.optJSONArray("items");ArrayList<Video> vids=new ArrayList<>();StringBuilder ids=new StringBuilder();
            if(raw!=null)for(int i=0;i<raw.length();i++){JSONObject x=raw.getJSONObject(i);JSONObject idObj=x.optJSONObject("id");String id=mode.equals("popular")?x.optString("id"):idObj==null?"":idObj.optString("videoId");if(id.isEmpty())continue;if(ids.length()>0)ids.append(",");ids.append(id);Video v=new Video();v.id=id;JSONObject sn=x.optJSONObject("snippet");v.title=sn==null?"":sn.optString("title");v.description=sn==null?"":sn.optString("description");v.channel=sn==null?"":sn.optString("channelTitle");v.channelId=sn==null?"":sn.optString("channelId");JSONObject th=sn==null?null:sn.optJSONObject("thumbnails");JSONObject medium=th==null?null:th.optJSONObject("medium");v.thumb=medium==null?"":medium.optString("url");if(mode.equals("popular")){JSONObject cd=x.optJSONObject("contentDetails");v.duration=cd==null?0:durationSeconds(cd.optString("duration"));}vids.add(v);}
            if(!vids.isEmpty()&&!mode.equals("popular")){
                JSONObject details=getJson("https://www.googleapis.com/youtube/v3/videos?part=contentDetails&id="+enc(ids.toString())+"&key="+enc(apiKey),false);JSONArray arr=details.optJSONArray("items");HashMap<String,Integer> durations=new HashMap<>();if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject x=arr.getJSONObject(i);JSONObject cd=x.optJSONObject("contentDetails");durations.put(x.optString("id"),cd==null?0:durationSeconds(cd.optString("duration")));}
                for(Video v:vids)v.duration=durations.containsKey(v.id)?durations.get(v.id):0;
            }
            Iterator<Video> it=vids.iterator();while(it.hasNext()){Video v=it.next();boolean shortByTime=maxShortSeconds>0&&v.duration>0&&v.duration<=maxShortSeconds;String text=(v.title+" "+v.description).toLowerCase(Locale.ROOT);boolean shortByTag=filterHashtag&&(text.contains("#shorts")||text.contains("#short"));if(shortByTime||shortByTag)it.remove();}
            ArrayList<Video> result=vids;handler.post(()->render(result));
        }catch(Exception e){handler.post(()->status("Помилка API: "+e.getMessage()+"\nПеревір API key, квоту та доступ до YouTube Data API v3."));}});
    }

    private void subscribe(String channelId){if(channelId==null||channelId.isEmpty()){status("Не вдалося визначити канал.");return;}pendingChannelId=channelId;authorize("subscribe");}
    private void performSubscribe(String channelId){executor.execute(()->{try{
        URL url=new URL("https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&key="+enc(apiKey));HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setRequestProperty("Authorization","Bearer "+accessToken);c.setRequestProperty("Content-Type","application/json; charset=UTF-8");
        JSONObject body=new JSONObject();JSONObject snippet=new JSONObject();JSONObject resource=new JSONObject();resource.put("kind","youtube#channel");resource.put("channelId",channelId);snippet.put("resourceId",resource);body.put("snippet",snippet);
        try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}
        int code=c.getResponseCode();InputStream stream=code>=200&&code<300?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();if(stream!=null){byte[] buf=new byte[4096];int n;while((n=stream.read(buf))>0)out.write(buf,0,n);}String response=out.toString("UTF-8");c.disconnect();
        if(code>=200&&code<300)handler.post(()->new AlertDialog.Builder(this).setMessage("Підписку оформлено.").setPositiveButton("OK",null).show());else handler.post(()->status("YouTube не дозволив оформити підписку (HTTP "+code+"): "+response));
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
        list.removeAllViews();if(videos.isEmpty()){status("Відео не знайдено або всі результати відфільтровано. Зміни параметри Shorts у налаштуваннях.");return;}
        for(Video v:videos){
            LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setBackgroundColor(surfaceBg);card.setPadding(dp(12),dp(8),dp(12),dp(14));
            FrameLayout thumbFrame=new FrameLayout(this);thumbFrame.setBackground(bg(chipBg,12));
            ImageView image=new ImageView(this);image.setBackground(bg(chipBg,12));image.setScaleType(ImageView.ScaleType.CENTER_CROP);thumbFrame.addView(image,new FrameLayout.LayoutParams(-1,-1));
            TextView duration=text(formatDuration(v.duration),12,Color.WHITE,true);duration.setPadding(dp(6),dp(3),dp(6),dp(3));duration.setBackground(bg(0xdd000000,5));
            FrameLayout.LayoutParams durationLp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);durationLp.setMargins(0,0,dp(7),dp(7));thumbFrame.addView(duration,durationLp);
            card.addView(thumbFrame,new LinearLayout.LayoutParams(-1,dp(195)));if(!v.thumb.isEmpty())loadImage(v.thumb,image);
            TextView title=text(v.title,16,primaryText,true);title.setMaxLines(2);title.setPadding(0,dp(8),0,dp(3));card.addView(title);
            TextView channel=text(v.channel,13,secondaryText,false);card.addView(channel);
            LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);
            TextView watch=text("Дивитися",13,primaryText,true);watch.setPadding(dp(12),dp(8),dp(16),dp(8));actions.addView(watch);
            TextView sub=text("Підписатися",13,0xffd32f2f,true);sub.setPadding(dp(12),dp(8),dp(12),dp(8));actions.addView(sub);card.addView(actions);
            View.OnClickListener play=view->{Intent i=new Intent(this,PlayerActivity.class);i.putExtra("videoId",v.id);startActivity(i);};
            thumbFrame.setOnClickListener(play);title.setOnClickListener(play);watch.setOnClickListener(play);sub.setOnClickListener(view->subscribe(v.channelId));
            list.addView(card);View line=new View(this);line.setBackgroundColor(dividerColor);list.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
        }
    }
    private void loadImage(String url,ImageView view){executor.execute(()->{try{HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setConnectTimeout(10000);Bitmap b=android.graphics.BitmapFactory.decodeStream(c.getInputStream());c.disconnect();handler.post(()->view.setImageBitmap(b));}catch(Exception ignored){}});}
    static class Video{String id,title,description,channel,channelId,thumb;int duration;}
    static class Channel{String id,title,thumb;}
}
