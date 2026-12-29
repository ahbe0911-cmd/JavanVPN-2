package de.blinkt.openvpn.javan;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only public team names are stored. Authentication stays inside Cloudflare One Agent. */
final class WarpOrganization {
    static final String PACKAGE="com.cloudflare.cloudflareoneagent";
    static final String STORE="https://play.google.com/store/apps/details?id="+PACKAGE;
    private static final String SUFFIX=".cloudflareaccess.com";
    private static final Pattern TEAM=Pattern.compile("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?");
    static String normalize(String value){
        if(value==null)return null;
        String t=value.trim().toLowerCase(Locale.ROOT);
        if(t.startsWith("https://")){
            try{
                URI u=URI.create(t);
                if(u.getUserInfo()!=null||u.getPort()!=-1||u.getQuery()!=null||u.getFragment()!=null||
                        u.getPath()!=null&&!u.getPath().isEmpty()&&!u.getPath().equals("/"))return null;
                t=u.getHost();if(t==null||!t.endsWith(SUFFIX))return null;
            }catch(IllegalArgumentException e){return null;}
        }
        if(t.endsWith(SUFFIX))t=t.substring(0,t.length()-SUFFIX.length());
        return TEAM.matcher(t).matches()?t:null;
    }
    static String enrollment(String team){
        String valid=normalize(team);
        if(valid==null)throw new IllegalArgumentException("Invalid Cloudflare team name");
        // Documented Cloudflare One mobile enrollment URL.
        return "cf1app://oneapp.cloudflare.com/team?name="+valid;
    }
}
