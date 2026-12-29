package de.blinkt.openvpn.javan;
public final class WarpOrganizationTest {
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args) {
        check("my-team".equals(WarpOrganization.normalize(" My-Team ")));
        check("my-team".equals(WarpOrganization.normalize("https://my-team.cloudflareaccess.com/")));
        check("my-team".equals(WarpOrganization.normalize("my-team.cloudflareaccess.com")));
        for(String invalid:new String[]{null,"","https://evil.com","https://my-team.cloudflareaccess.com.evil.example",
                "https://my-team.cloudflareaccess.com/path","https://user@my-team.cloudflareaccess.com",
                "https://my-team.cloudflareaccess.com?token=abc","my-team&next=evil","-my-team","my-team-"}) {
            check(WarpOrganization.normalize(invalid)==null);
        }
        check("cf1app://oneapp.cloudflare.com/team?name=my-team".equals(WarpOrganization.enrollment("my-team")));
    }
}
