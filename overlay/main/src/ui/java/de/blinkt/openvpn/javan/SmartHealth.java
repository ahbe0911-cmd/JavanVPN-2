package de.blinkt.openvpn.javan;

import android.content.Context;
import android.net.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

/** One minimal HTTPS request over the Android VPN network, never over a direct fallback. */
final class SmartHealth {
    static final String URL_204="https://cp.cloudflare.com/generate_204";
    static final String URL_204_BACKUP="https://www.gstatic.com/generate_204";
    static Network active(Context context){
        try{ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
            return cm==null?null:cm.getActiveNetwork();}catch(RuntimeException e){return null;}
    }
    static boolean isVpn(Context context,Network network){
        if(network==null)return false;
        try{ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
            NetworkCapabilities caps=cm==null?null:cm.getNetworkCapabilities(network);
            return caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);}catch(RuntimeException e){return false;}
    }
    static boolean hasVisibleVpn(Context context){
        try{ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
            if(cm==null)return false;
            for(Network n:cm.getAllNetworks())if(isVpn(context,n))return true;
            return false;}catch(RuntimeException e){return isVpn(context,active(context));}
    }
    static boolean verify(Context context,boolean alternative){
        Network network=active(context);
        if(!isVpn(context,network))return false;
        HttpsURLConnection connection=null;
        try{
            ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
            LinkProperties props=cm==null?null:cm.getLinkProperties(network);
            if(props==null||props.getRoutes().stream().noneMatch(RouteInfo::isDefaultRoute))return false;
            connection=(HttpsURLConnection)network.openConnection(new URL(alternative?URL_204_BACKUP:URL_204));
            connection.setConnectTimeout(1450);connection.setReadTimeout(1800);
            connection.setRequestMethod("GET");connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);connection.setRequestProperty("Cache-Control","no-cache");
            return connection.getResponseCode()==204&&network.equals(active(context))&&isVpn(context,network);
        }catch(Exception e){return false;}
        finally{if(connection!=null)connection.disconnect();}
    }
}
