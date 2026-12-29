package de.blinkt.openvpn.javan;

import java.util.*;
import java.util.regex.Pattern;

/** Local heuristic; no network, no package-name-based claim of actual nationality. */
public final class IranianAppDetector {
    public static final Set<String> KNOWN=Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        "ir.nasim","ir.resaneh1.iptv","ir.medu.shad","ir.eitaa.messenger",
        "mob.banking.android.sepah","com.isc.bsinew","com.pmb.mobile","com.tosan.dara.postbank")));
    private static final Pattern PERSIAN=Pattern.compile("[\\u0600-\\u06FF]");
    private static final String[] BANK={"bank","mbanking","hamrah","banket","blubank","wepod","sadad","shaparak","asanpardakht","behpardakht","tosan","isc","mellat","melli","sepah","tejarat","saderat","pasargad","saman","parsian","shahr","ayandeh","refah","keshavarzi","maskan","resalat","mehr","بانک","پرداخت","شاپرک","ساداد"};
    private static final String[] LOCAL={"eitaa","bale","rubika","soroush","igap","shad","snapp","tapsi","digikala","divar","sheypoor","torob","basalam","bazaar","myket","neshan","balad","aparat","filimo","namava","telewebion","mci","irancell","rightel","tamin","sakhad","mygov","dolat"};
    private IranianAppDetector(){}
    public static final class Result {
        public final boolean iranian,bank;public final String reason;
        Result(boolean iranian,boolean bank,String reason){this.iranian=iranian;this.bank=bank;this.reason=reason;}
    }
    private static boolean containsAny(String s,String[] keys){for(String k:keys)if(s.contains(k))return true;return false;}
    public static Result detect(String pkg,String label,boolean system){
        String p=pkg==null?"":pkg.toLowerCase(Locale.ROOT),n=label==null?"":label.toLowerCase(Locale.ROOT);
        String text=p+" "+n;boolean bank=containsAny(text,BANK);
        if(KNOWN.contains(p))return new Result(true,bank,"شناخته‌شده");
        if(system)return new Result(false,false,"سیستمی");
        if(PERSIAN.matcher(n).find())return new Result(true,bank,"نام فارسی/عربی");
        if(p.startsWith("ir.")||p.contains(".ir."))return new Result(true,bank,"شناسه ایرانی");
        if(bank||containsAny(text,LOCAL))return new Result(true,bank,"کلیدواژه");
        return new Result(false,false,"");
    }
    public static Set<String> effective(Set<String> direct,Set<String> automatic,Set<String> forced,Set<String> installed,boolean enabled,String ownPackage){
        Set<String> result=new HashSet<>(direct);
        if(enabled)result.addAll(automatic);
        result.removeAll(forced);result.remove(ownPackage);result.retainAll(installed);return result;
    }
}

