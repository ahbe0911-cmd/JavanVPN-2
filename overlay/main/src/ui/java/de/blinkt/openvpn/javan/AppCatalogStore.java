package de.blinkt.openvpn.javan;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** A single versioned, atomic local snapshot. An empty successful catalog is valid. */
final class AppCatalogStore {
    private final SharedPreferences prefs;
    AppCatalogStore(Context c) {
        prefs=c.getSharedPreferences("javan_app_catalog",Context.MODE_PRIVATE);
    }
    AppCatalogIndex read() {
        String raw=prefs.getString("snapshot",null);
        if(raw==null)return null;
        try {
            JSONObject root=new JSONObject(raw);
            if(root.getInt("schema")!=AppCatalogIndex.SCHEMA)return null;
            JSONArray rows=root.getJSONArray("entries");
            List<AppCatalogIndex.Entry> records=new ArrayList<>();
            for(int i=0;i<rows.length();i++){
                JSONObject e=rows.getJSONObject(i);
                records.add(new AppCatalogIndex.Entry(e.getString("pkg"),e.getString("name"),
                    e.getBoolean("launchable"),e.getBoolean("iranian"),e.getBoolean("bank"),
                    e.getString("reason"),e.getLong("installed"),e.getLong("updated")));
            }
            return new AppCatalogIndex(root.getString("locale"),records);
        }catch(JSONException|IllegalArgumentException e){return null;}
    }
    boolean write(AppCatalogIndex index) {
        try {
            JSONArray rows=new JSONArray();
            for(AppCatalogIndex.Entry e:index.entries)rows.put(new JSONObject()
                .put("pkg",e.pkg).put("name",e.name).put("launchable",e.launchable)
                .put("iranian",e.iranian).put("bank",e.bank).put("reason",e.reason)
                .put("installed",e.installedAt).put("updated",e.updatedAt));
            String raw=new JSONObject().put("schema",AppCatalogIndex.SCHEMA)
                .put("locale",index.locale).put("entries",rows).toString();
            // Only called on the catalog worker. Do not claim a durable cache on failure.
            return !Thread.currentThread().isInterrupted()&&prefs.edit().putString("snapshot",raw).commit();
        }catch(JSONException e){return false;}
    }
}

