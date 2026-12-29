// SPDX-License-Identifier: GPL-2.0-only
package de.blinkt.openvpn.javan;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Only this process loads libXray. The main process may already host WireGuard's Go runtime. */
public final class RayProvider extends ContentProvider {
    static Uri uri(Context c) { return Uri.parse("content://" + c.getPackageName() + ".xray"); }

    // Pass large subscriptions over a pipe, never in the Binder transaction or a plaintext file.
    static void update(Context c, String old, String id, String input, int deleteIndex) throws Exception {
        Bundle args = new Bundle();
        args.putString("id", id);
        args.putInt("deleteIndex", deleteIndex);
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createReliablePipe();
        try (ParcelFileDescriptor read = pipe[0]) {
            if (input != null) args.putParcelable("input",read);
            new Thread(() -> {
                try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                    if (input != null) out.write(input.getBytes(StandardCharsets.UTF_8));
                } catch (IOException ignored) { }
            }, "ray-input").start();
            Bundle reply = c.getContentResolver().call(uri(c), "update", old, args);
            if (reply == null || !reply.getBoolean("ok")) throw new IOException();
        }
    }

    @Override public Bundle call(String method, String old, Bundle args) {
        if (Binder.getCallingUid() != android.os.Process.myUid()) throw new SecurityException();
        Bundle reply = new Bundle();
        if ("status".equals(method)) {
            reply.putString("key", RayService.key);
            reply.putLong("started", RayService.started);
            reply.putInt("policy", RayService.policy);
            reply.putString("userStoppedKey",RayService.userStoppedKey);
            return reply;
        }
        if ("smartProbe".equals(method)) return smartProbe(old);
        if (args == null) return reply;
        if ("refresh".equals(method)) return refresh(args);
        if (!"update".equals(method)) return reply;
        return mutate(old, args);
    }

    private synchronized Bundle smartProbe(String key) {
        Bundle reply=new Bundle();
        if(key==null||RayService.key!=null)return reply;
        try{reply.putBoolean("ok",RayCore.smartProbe(RayUi.selected(new RayStore(getContext()).read(),key)));}
        catch(Exception|LinkageError ignored){}
        return reply;
    }

    private synchronized Bundle mutate(String old, Bundle args) {
        Bundle reply = new Bundle();
        try (ParcelFileDescriptor fd = args.getParcelable("input")) {
            if (RayService.key != null) return reply;
            RayStore store = new RayStore(getContext());
            JSONObject groups = store.read();
            JSONObject previous = groups.optJSONObject(old);
            int deleteIndex = args.getInt("deleteIndex", -1);
            groups.remove(old);
            if (deleteIndex >= 0) {
                if (previous == null || fd != null) return reply;
                JSONArray nodes = previous.getJSONArray("nodes");
                if (deleteIndex >= nodes.length()) return reply;
                nodes.remove(deleteIndex);
                // New group ID invalidates a potentially shifted selection.
                if (nodes.length() != 0) groups.put(args.getString("id"), previous);
            } else if (fd != null) {
                String input;
                try (InputStream stream = new ParcelFileDescriptor.AutoCloseInputStream(fd)) {
                    input = RayInput.read(stream).trim();
                }
                String url = input.regionMatches(true,0,"https://",0,8) && !input.contains("\n") ? input : "";
                JSONArray nodes = RayCore.parse(url.isEmpty() ? input : RayStore.download(url));
                JSONObject group = new JSONObject().put("url",url).put("nodes",nodes);
                if (!url.isEmpty()) group.put("updatedAt", System.currentTimeMillis());
                groups.put(args.getString("id"), group);
            }
            store.save(groups);
            reply.putBoolean("ok",true);
        } catch (Exception | LinkageError ignored) { /* Never send native errors or credentials to logs. */ }
        return reply;
    }

    private synchronized Bundle refresh(Bundle args) {
        Bundle reply = new Bundle();
        if (RayService.key != null) return reply;
        try {
            RayStore store = new RayStore(getContext());
            JSONObject groups = store.read();
            boolean dirty = RaySubscription.refresh(groups, System.currentTimeMillis(), args.getInt("hours", 0),
                    args.getBoolean("opening"), url -> RayCore.parse(RayStore.download(url)));
            // A connection may have started while fetching. Never change its stored selection.
            if (dirty && RayService.key == null) {
                store.save(groups);
                getContext().getContentResolver().notifyChange(uri(getContext()), null, 0);
            }
            reply.putBoolean("ok",true);
        } catch (Exception | LinkageError ignored) { }
        return reply;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String o) { return null; }
    @Override public Uri insert(Uri u,ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u,ContentValues v,String s,String[] a) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u,String s,String[] a) { throw new UnsupportedOperationException(); }
}
