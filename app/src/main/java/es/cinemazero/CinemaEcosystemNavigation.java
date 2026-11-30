package es.cinemazero;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/** Routing of the native owner, tablet companion and explicit party browser. */
final class CinemaEcosystemNavigation {
    interface Actions {
        String ownerRoomUrl();
        String currentRoomUrl();
        boolean isActiveRoom();
        void showSession(int step);
        void invalidate();
        void withReachableRoom(Runnable action);
    }
    private final Activity activity;
    private final Actions actions;
    CinemaEcosystemNavigation(Activity activity,Actions actions){this.activity=activity;this.actions=actions;}

    void openEcosystem(){
        // The explicit owner tap wins over any delayed browser / share action.
        actions.invalidate();
        if(actions.ownerRoomUrl()==null){
            new CinemaDialog.Builder(activity)
                .setTitle("Ecosistema CINEMA ZERO")
                .setMessage("¿Este dispositivo va a dirigir una sala o acompañarla?")
                .setItems(new CharSequence[]{"Crear sala como anfitrión",
                    "Unirme como segunda pantalla"},(dialog,choice)->{
                        if(choice==0)actions.showSession(0);
                        else openTabletCompanion();
                    }).show();
            return;
        }
        if(!actions.isActiveRoom()){
            CinemaNotice.makeText(activity,"Tu sala no está conectada. Vuelve a Salas y crea o recupera la sala.",
                Toast.LENGTH_LONG).show();
            actions.showSession(2);
            return;
        }
        try{
            // Manage the host ONLY inside Android. Never redirect owner access
            // to Chrome or expose its private credentials to an external app.
            activity.startActivity(new Intent(activity,RemoteControlActivity.class)
                // Reuse an already-open controller instead of piling up
                // extra WebRTC/Cast screens after returning from Chrome.
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(RemoteControlActivity.EXTRA_OWNER_INVITE,actions.ownerRoomUrl()));
        }catch(RuntimeException launchFailure){
            android.util.Log.e("CinemaOwner","Native owner remote could not start",launchFailure);
            CinemaNotice.makeText(activity,"No se pudo abrir el mando. Tu sala sigue en Salas.",
                Toast.LENGTH_LONG).show();
        }
    }
    void openTabletCompanion(){
        activity.startActivity(new Intent(activity,TabletCompanionActivity.class));
    }
    void shareTabletLink(){
        if(actions.currentRoomUrl()==null){
            CinemaNotice.makeText(activity,"Inicia la sala antes de invitar una tablet",Toast.LENGTH_LONG).show();
            actions.showSession(0);return;
        }
        // Guest PIN only. Never include the owner's remote-control secret.
        String tablet=actions.currentRoomUrl()+"&view=companion";
        Intent send=new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT,
            "CINEMA ZERO · Segunda pantalla\nConecta la tablet a la misma Wi-Fi y abre:\n"+tablet);
        activity.startActivity(Intent.createChooser(send,"Enviar enlace para tablet"));
    }
    void openSalaViva(){
        if(actions.ownerRoomUrl()==null){
            CinemaNotice.makeText(activity,"Crea una sala privada para activar Sala Viva",Toast.LENGTH_SHORT).show();
            actions.showSession(0);return;
        }
        actions.withReachableRoom(()->{
            try{
                activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(actions.ownerRoomUrl()+"&view=party")));
            }catch(RuntimeException browserUnavailable){
                CinemaNotice.makeText(activity,"No se puede abrir Sala Viva en un navegador de este dispositivo.",
                    Toast.LENGTH_LONG).show();
            }
        });
    }
}
