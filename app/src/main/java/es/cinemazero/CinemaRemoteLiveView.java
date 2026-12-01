package es.cinemazero;

import android.app.Activity;
import android.content.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;
import static es.cinemazero.CinemaUiFactory.*;

/** Remote LIVE setup and chat presentation; does not own the active room or capture service. */
final class CinemaRemoteLiveView {
    private final Activity activity;
    private final CinemaUiFactory design;
    private final Consumer<View> scrollTo;
    private LinearLayout remote;
    private EditText remoteOriginInput,remoteKeyInput,remoteChatInput;
    private TextView remoteStatusText,remoteInviteText,remoteChatFeed,remoteChatStatus;
    private Button remoteCopyButton,remoteChatSend;
    private String pendingRemoteDraft=null,pendingRemoteInvite="",lastRemoteChat="";
    CinemaRemoteLiveView(Activity activity,CinemaUiFactory design,Consumer<View> scrollTo){
        this.activity=activity;this.design=design;this.scrollTo=scrollTo;
    }
    private int dp(float v){return design.dp(v);}
    private TextView text(String content,int size,int color){return design.text(content,size,color);}
    private Button button(String title){return design.button(title);}
    private TextView kicker(String label){return design.kicker(label);}
    private LinearLayout panel(LinearLayout parent){return design.panel(parent);}
    private void gap(LinearLayout parent,int amount){design.gap(parent,amount);}
    private void addButton(LinearLayout card,Button b,boolean accent){design.addButton(card,b,accent);}
    private void sectionLead(LinearLayout parent,int art,String overline,String title,String subtitle,int accent){design.sectionLead(parent,art,overline,title,subtitle,accent);}
    private LinearLayout actionTile(int vector,String title,String description,int accent,Runnable action){return design.actionTile(vector,title,description,accent,action);}
    private android.graphics.drawable.GradientDrawable rounded(int fill,int border,int radius){return design.rounded(fill,border,radius);}
    private static void setTextIfChanged(TextView view,String value){
        if(!android.text.TextUtils.equals(view.getText(),value))view.setText(value);
    }
    void build(LinearLayout livePage){
        remote=panel(livePage);
        sectionLead(remote,R.drawable.cz_art_invite,"OTRA RED · OPCIONAL",
            "Comparte a distancia",null,CZ_LILAC);
        remote.addView(text("Primero inicia LIVE SHARE. Para conectarte desde redes diferentes se necesita un servidor independiente con HTTPS y TURN configurado. No se publica directamente tu móvil en Internet.",13,CZ_MUTED));
        Button remoteOptions=button("⚙  Configurar acceso HTTPS");
        addButton(remote,remoteOptions,false);
        LinearLayout remoteSettings=new LinearLayout(activity);
        remoteSettings.setOrientation(LinearLayout.VERTICAL);
        remoteSettings.setPadding(dp(10),dp(12),dp(10),dp(12));
        remoteSettings.setBackground(rounded(CZ_RAISED,CZ_BORDER,13));
        remoteSettings.setVisibility(View.GONE);
        remote.addView(remoteSettings);
        remoteOptions.setOnClickListener(v->{
            boolean expandedRemote=remoteSettings.getVisibility()!=View.VISIBLE;
            remoteSettings.setVisibility(expandedRemote?View.VISIBLE:View.GONE);
            remoteOptions.setText(expandedRemote?"⌃  Ocultar configuración":"⚙  Configurar acceso HTTPS");
        });
        remoteOriginInput=new EditText(activity);
        remoteOriginInput.setTextColor(CZ_TEXT);
        remoteOriginInput.setHintTextColor(CZ_MUTED);
        remoteOriginInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        remoteOriginInput.setSingleLine(true);
        remoteOriginInput.setHint("https://cine.tudominio.com");
        remoteOriginInput.setText(activity.getSharedPreferences("form",android.content.Context.MODE_PRIVATE)
            .getString("remoteOrigin",activity.getString(R.string.cinema_public_origin)));
        remoteOriginInput.setPadding(dp(13),dp(12),dp(13),dp(12));
        remoteOriginInput.setBackground(rounded(CZ_INPUT,CZ_BORDER,11));
        TextView remoteOriginLabel=kicker("URL HTTPS DEL SERVIDOR REMOTO");
        remoteOriginInput.setId(View.generateViewId());remoteOriginLabel.setLabelFor(remoteOriginInput.getId());
        remoteSettings.addView(remoteOriginLabel);
        remoteSettings.addView(remoteOriginInput);
        remoteKeyInput=new EditText(activity);
        remoteKeyInput.setContentDescription("Clave privada de acceso remoto");
        remoteKeyInput.setTextColor(CZ_TEXT);
        remoteKeyInput.setHintTextColor(CZ_MUTED);
        remoteKeyInput.setSingleLine(true);
        remoteKeyInput.setHint("Clave de acceso al servidor (32+ caracteres)");
        remoteKeyInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        remoteKeyInput.setPadding(dp(13),dp(12),dp(13),dp(12));
        remoteKeyInput.setBackground(rounded(CZ_INPUT,CZ_BORDER,11));
        gap(remoteSettings,10);
        remoteSettings.addView(remoteKeyInput);
        Button remoteStart=button("◎ Habilitar acceso remoto LIVE");
        addButton(remoteSettings,remoteStart,true);
        remoteStart.setOnClickListener(v->{
            boolean activeLive=SessionVault.preferences(activity).getBoolean("live",false);
            if(!activeLive){
                CinemaNotice.makeText(activity,"Inicia primero LIVE SHARE con consentimiento Android",Toast.LENGTH_LONG).show();
                return;
            }
            String origin=remoteOriginInput.getText().toString().trim();
            String secret=remoteKeyInput.getText().toString().trim();
            activity.getSharedPreferences("form",android.content.Context.MODE_PRIVATE).edit().putString("remoteOrigin",origin).apply();
            Intent command=new Intent(activity,ShareService.class).setAction(ShareService.ACTION_REMOTE_START)
                .putExtra(ShareService.EXTRA_REMOTE_ORIGIN,origin)
                .putExtra(ShareService.EXTRA_REMOTE_KEY,secret);
            activity.startService(command);
            remoteKeyInput.getText().clear(); // Never persist an enrollment secret.
            remoteStatusText.setText("Negociando sala remota por HTTPS…");
        });
        Button remoteStop=button("■ Detener solo acceso remoto");
        addButton(remote,remoteStop,false);
        remoteStop.setOnClickListener(v->activity.startService(
            new Intent(activity,ShareService.class).setAction(ShareService.ACTION_REMOTE_STOP)));
        remoteStatusText=text("Acceso remoto no configurado",13,CZ_SUCCESS);
        remote.addView(remoteStatusText);
        remoteInviteText=text("El enlace HTTPS privado aparecerá aquí.",12,CZ_TEXT);
        remoteInviteText.setTextIsSelectable(true);
        remote.addView(remoteInviteText);
        remoteCopyButton=button("▢ Copiar invitación remota");
        addButton(remote,remoteCopyButton,false);
        remoteCopyButton.setEnabled(false);
        remoteCopyButton.setOnClickListener(v->{
            String url=SessionVault.preferences(activity).getString("remoteWatchUrl","");
            if(url.isEmpty())return;
            ((android.content.ClipboardManager)activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("CINEMA ZERO remoto",url));
            CinemaNotice.makeText(activity,"Enlace remoto privado copiado (incluye PIN)",Toast.LENGTH_SHORT).show();
        });
        remote.addView(kicker("CHAT DEL DIRECTO REMOTO"));
        remoteChatFeed=text("Sin mensajes",13,CZ_TEXT);
        ScrollView chatScroll=new ScrollView(activity);chatScroll.addView(remoteChatFeed);
        remote.addView(chatScroll,new LinearLayout.LayoutParams(-1,dp(180)));
        remoteChatInput=new EditText(activity);remoteChatInput.setTextColor(CZ_TEXT);remoteChatInput.setHintTextColor(CZ_MUTED);
        remoteChatInput.setContentDescription("Mensaje para los espectadores");
        remoteChatInput.setHint("Escribe a los espectadores");remoteChatInput.setSingleLine(true);
        remoteChatInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(160)});
        remote.addView(remoteChatInput);
        remoteChatSend=button("Enviar mensaje");addButton(remote,remoteChatSend,false);remoteChatSend.setEnabled(false);
        remoteChatStatus=text("",12,CZ_MUTED);remoteChatStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);remote.addView(remoteChatStatus);
        remoteChatSend.setOnClickListener(v->{
            String draft=remoteChatInput.getText().toString();
            if(ShareService.sendRemoteChat(draft)){
                pendingRemoteDraft=draft;pendingRemoteInvite=SessionVault.preferences(activity).getString("remoteWatchUrl","");
                remoteChatSend.setEnabled(false);remoteChatStatus.setText("Enviando…");
            }else remoteChatStatus.setText("Escribe un mensaje y espera a que la sala esté disponible.");
        });
        remote.addView(text("La clave de servidor se borra del formulario después de enviarla, sin guardarla. El enlace remoto incluye PIN en el fragmento; compártelo solo con invitados. TURN puede generar tráfico facturable según el proveedor.",12,CZ_MUTED));
    }
    void attachTeaser(LinearLayout livePage){
        // LIVE keeps the main action visible and folds away advanced remote enrollment.
        remote.setVisibility(View.GONE);
        LinearLayout remoteTeaser=actionTile(R.drawable.cz_art_invite,
            "Conectar otra red","Acceso HTTPS opcional con servidor y TURN.",
            CZ_LILAC,()->{
                boolean opening=remote.getVisibility()!=View.VISIBLE;
                remote.setVisibility(opening?View.VISIBLE:View.GONE);
                if(opening)scrollTo.accept(remote);
            });
        livePage.addView(remoteTeaser,livePage.indexOfChild(remote),
            new LinearLayout.LayoutParams(-1,-2));

    }
    void render(){
        if(remoteStatusText!=null){
            String state=SessionVault.preferences(activity)
                .getString("remoteState","Acceso remoto no configurado");
            String invite=SessionVault.preferences(activity)
                .getString("remoteWatchUrl","");
            setTextIfChanged(remoteStatusText,state);
            setTextIfChanged(remoteInviteText,invite.isEmpty()?
                "Sin enlace remoto. Conecta el servidor HTTPS después de iniciar LIVE.":invite);
            remoteCopyButton.setEnabled(!invite.isEmpty());
            if(remoteChatSend!=null){
                boolean busy=ShareService.remoteChatBusy();String chatState=ShareService.remoteChatStatus();
                remoteChatSend.setEnabled(!invite.isEmpty()&&!busy);
                setTextIfChanged(remoteChatStatus,chatState);
                if(pendingRemoteDraft!=null&&!busy){
                    if(invite.equals(pendingRemoteInvite)&&"Mensaje enviado".equals(chatState)&&pendingRemoteDraft.equals(remoteChatInput.getText().toString()))remoteChatInput.getText().clear();
                    pendingRemoteDraft=null;pendingRemoteInvite="";
                }
                String snapshot=ShareService.remoteChatSnapshot();
                if(!snapshot.equals(lastRemoteChat)){
                    lastRemoteChat=snapshot;StringBuilder messages=new StringBuilder();
                    try{org.json.JSONArray chat=new org.json.JSONArray(snapshot);for(int i=0;i<chat.length();i++){
                        org.json.JSONObject item=chat.optJSONObject(i);if(item!=null)messages.append(item.optString("name")).append(": ").append(item.optString("text")).append('\n');
                    }}catch(org.json.JSONException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);}
                    setTextIfChanged(remoteChatFeed,messages.length()==0?"Sin mensajes":messages.toString());
                }
            }
        }
    }
}
