import de.blinkt.openvpn.javan.IranianAppDetector;
import de.blinkt.openvpn.javan.CountryParser;
import java.util.*;
public class SmartUiTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static Set<String> set(String... s){return new HashSet<>(Arrays.asList(s));}
    public static void main(String[] args){
        check(IranianAppDetector.detect("com.example.banket","Banket",false).iranian,"Banket");
        check(IranianAppDetector.detect("com.example.banket","Banket",false).bank,"bank tag");
        check(IranianAppDetector.detect("com.example.app","همراه بانک ملت",false).iranian,"Persian");
        check(IranianAppDetector.detect("ir.example","Example",false).iranian,"prefix");
        check(IranianAppDetector.detect("com.ir.example","Example",false).iranian,"middle");
        check(IranianAppDetector.detect("com.isc.bsinew","Bank",true).iranian,"known");
        check(!IranianAppDetector.detect("com.android.system","بانک",true).iranian,"system");
        check(!IranianAppDetector.detect("com.example.weather","Weather",false).iranian,"unrelated");
        Set<String> direct=set("manual","forced","missing"),auto=set("banket","forced","own"),forced=set("forced"),installed=set("manual","banket","forced","own");
        check(IranianAppDetector.effective(direct,auto,forced,installed,true,"own").equals(set("manual","banket")),"override/installed");
        check(IranianAppDetector.effective(direct,auto,forced,installed,false,"own").equals(set("manual")),"disabled");
        for(String[] pair:new String[][]{{"America_ahbe00_5170260_us","US"},{"Germany_ahbe00_5170260_de","DE"},{"Turkey_ahbe00_5170260_tr","TR"},{"Netherlands","NL"},{"UK","GB"},{"France.ovpn","FR"},
            {"DE_wg_eeaa5073","DE"},{"TR_wg_eeaa5073","TR"},{"nl01_wireguard.conf","NL"},
            {"wg-uk-02.conf","GB"},{"wireguard-FR-2","FR"},{"client_de.conf","DE"}}){
            CountryParser.Country c=CountryParser.parse(pair[0]);check(pair[1].equals(c.code),"country "+pair[0]);check(c.flag.codePointCount(0,c.flag.length())==2,"flag");check(c.raw.equals(pair[0]),"raw preserved");
        }
        check(CountryParser.parse("unidentified_profile_123").code.isEmpty(),"unknown");
    }
}

