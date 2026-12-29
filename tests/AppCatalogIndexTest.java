package de.blinkt.openvpn.javan;

import java.util.*;

public final class AppCatalogIndexTest {
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static AppCatalogIndex.Entry entry(String p,long first,long last,boolean iran){
        return new AppCatalogIndex.Entry(p,p,true,iran,false,"test",first,last);
    }
    public static void main(String[] args){
        AppCatalogIndex.Entry a=entry("ir.alpha",1,2,true), b=entry("com.beta",3,4,false);
        AppCatalogIndex initial=new AppCatalogIndex("fa-IR",Arrays.asList(a,b));
        check(initial.reusable("fa-IR","ir.alpha",1,2)==a,"unchanged metadata reused");
        check(initial.reusable("fa-IR","ir.alpha",1,3)==null,"update invalidates");
        check(initial.reusable("fa-IR","ir.alpha",7,2)==null,"reinstall invalidates");
        check(initial.reusable("en-US","ir.alpha",1,2)==null,"locale changes classification input");
        check(initial.reusable("fa-IR","ir.new",1,2)==null,"new package needs detection");
        check(new AppCatalogIndex("fa-IR",Arrays.asList(a,b)).unchangedFrom(initial),"no rewrite when unchanged");
        AppCatalogIndex.Entry c=entry("ir.new",5,6,true);
        AppCatalogIndex next=new AppCatalogIndex("fa-IR",Arrays.asList(b,c));
        check(!next.unchangedFrom(initial),"install/remove changes snapshot");
        check(!next.installed.contains(a.pkg)&&!next.detected.contains(a.pkg),"deleted app removed");
        check(next.detected.contains(c.pkg),"new Iranian app added");
        Set<String> direct=new HashSet<>(Arrays.asList(a.pkg,b.pkg));
        Set<String> forced=Collections.singleton(c.pkg);
        check(IranianAppDetector.effective(direct,next.detected,forced,next.installed,true,"own").equals(Collections.singleton(b.pkg)),"manual override and removal preserved");
        AppCatalogIndex empty=new AppCatalogIndex("fa-IR",Collections.emptyList());
        check(empty.installed.isEmpty()&&empty.detected.isEmpty(),"empty snapshot valid");
        try{new AppCatalogIndex("fa-IR",Arrays.asList(a,a));throw new AssertionError("duplicate accepted");}
        catch(IllegalArgumentException expected){}
    }
}

