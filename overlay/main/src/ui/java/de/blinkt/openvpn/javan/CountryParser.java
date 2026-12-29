package de.blinkt.openvpn.javan;

import java.util.*;
import java.util.regex.Pattern;

/** Country inferred from profile label only; never alters actual configuration. */
public final class CountryParser {
    private static final Set<String> ISO=new HashSet<>(Arrays.asList(Locale.getISOCountries()));
    private static final Map<String,String> ALIAS=new LinkedHashMap<>();
    static {
        String[][] pairs={{"US","america","united states","united states of america","usa"},{"GB","uk","united kingdom","britain","england","london"},{"DE","germany","deutschland"},{"TR","turkey","turkiye","türkiye"},{"NL","netherlands","holland"},{"FR","france"},{"CA","canada"},{"CH","switzerland"},{"AE","uae","united arab emirates"},{"SE","sweden"},{"NO","norway"},{"FI","finland"},{"DK","denmark"},{"ES","spain"},{"IT","italy"},{"AT","austria"},{"PL","poland"},{"BE","belgium"},{"JP","japan"},{"KR","south korea","korea"},{"SG","singapore"},{"HK","hong kong"},{"AU","australia"},{"IN","india"},{"IR","iran"},{"RU","russia"},{"CZ","czechia","czech republic"},{"IE","ireland"},{"PT","portugal"},{"BR","brazil"},{"ZA","south africa"},{"MX","mexico"},{"RO","romania"},{"GR","greece"},{"UA","ukraine"},{"AM","armenia"},{"GE","georgia"},{"IQ","iraq"},{"QA","qatar"},{"SA","saudi arabia"},{"OM","oman"},{"NZ","new zealand"},{"ID","indonesia"},{"MY","malaysia"},{"TH","thailand"},{"VN","vietnam"},{"TW","taiwan"}};
        for(String[] pair:pairs)for(int i=1;i<pair.length;i++)ALIAS.put(pair[i],pair[0]);
    }
    private CountryParser(){}
    public static final class Country {
        public final String code,name,flag,raw;
        Country(String code,String name,String flag,String raw){this.code=code;this.name=name;this.flag=flag;this.raw=raw;}
    }
    public static Country parse(String input){
        String raw=input==null||input.trim().isEmpty()?"پروفایل":input.trim();
        String normalized=raw.toLowerCase(Locale.ROOT).replaceFirst("\\.(?:ovpn|conf)$","").replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
        String code="";
        String[] parts=normalized.split(" ");String last=parts[parts.length-1].toUpperCase(Locale.ROOT);
        if("UK".equals(last))last="GB";
        if(last.length()==2&&ISO.contains(last))code=last;
        if(code.isEmpty()){
            for(Map.Entry<String,String> e:ALIAS.entrySet())if(Pattern.compile("(?:^| )"+Pattern.quote(e.getKey())+"(?:$| )").matcher(normalized).find()){code=e.getValue();break;}
        }
        // Provider labels include DE_wg_x, wg-TR-02 and nl01_wireguard.
        if(code.isEmpty()){
            for(int i=0;i<Math.min(parts.length,2);i++){
                if(i==1&&!parts[0].matches("wg|wireguard|vpn|ovpn|openvpn")) break;
                String prefix=parts[i].replaceFirst("[0-9]+$","").toUpperCase(Locale.ROOT);
                if("UK".equals(prefix))prefix="GB";
                if(ISO.contains(prefix)){code=prefix;break;}
            }
        }
        if(code.isEmpty())return new Country("",raw,"",raw);
        String name=new Locale("",code).getDisplayCountry(new Locale("fa","IR"));
        if(code.equals("US"))name="ایالات متحده";else if(code.equals("GB"))name="بریتانیا";
        String flag=new String(Character.toChars(0x1F1E6+code.charAt(0)-'A'))+new String(Character.toChars(0x1F1E6+code.charAt(1)-'A'));
        return new Country(code,name,flag,raw);
    }
}

