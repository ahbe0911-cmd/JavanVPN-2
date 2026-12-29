// SPDX-License-Identifier: GPL-2.0-only
package de.blinkt.openvpn.javan;

import android.app.*;
import android.content.*;
import android.net.VpnService;
import android.os.Bundle;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class RayUi extends Fragment {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private volatile JSONObject groups = new JSONObject();
    private boolean busy,loaded;
    private String pending;
    private boolean diskDirty;
    private boolean observed;
    private final android.database.ContentObserver observer = new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            if (!isAdded()) return;
            if (busy) diskDirty = true; else load(null, null);
        }
    };

    private JavanHomeActivity host() { return (JavanHomeActivity) getActivity(); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) pending = state.getString("pending");
        load(null, null);
    }

    @Override public void onResume() {
        super.onResume();
        if (!observed) {
            host().getContentResolver().registerContentObserver(RayProvider.uri(host()), false, observer);
            observed = true;
        }
        RayRefreshJob.schedule(host(), true);
        if (busy) diskDirty = true; else load(null, null);
    }

    @Override public void onPause() {
        if (observed) {
            host().getContentResolver().unregisterContentObserver(observer);
            observed = false;
        }
        super.onPause();
    }

    private void checkDirty() {
        if (diskDirty) { diskDirty = false; load(null, null); }
    }

    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("pending", pending);
    }

    static JSONObject selected(JSONObject groups, String key) throws Exception {
        String[] parts = key.split("/");
        return groups.getJSONObject(parts[0]).getJSONArray("nodes").getJSONObject(Integer.parseInt(parts[1]));
    }

    private final Map<String,String> labels = new LinkedHashMap<>();
    private boolean polling;

    Map<String,String> names() { return labels; }
    boolean loading(){return busy;}
    boolean loaded(){return loaded;}
    String selection() { return host().rayKey(); }

    void poll() {
        if (polling || busy || !isAdded()) return;
        polling = true;
        android.content.Context context = host().getApplicationContext();
        IO.execute(() -> {
            Bundle result;
            try { result = context.getContentResolver().call(RayProvider.uri(context),"status",null,null); }
            catch (RuntimeException e) { result = null; }
            Bundle snapshot = result;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                polling = false;
                if (isAdded() && snapshot != null) host().rayStatus(snapshot);
            });
        });
    }

    ServerLatency.Target target(String id) throws Exception {
        JSONObject node=selected(groups,id.substring(4));
        JSONObject settings=node.getJSONObject("settings");
        JSONArray servers=settings.optJSONArray("vnext");
        if(servers==null)servers=settings.optJSONArray("servers");
        JSONObject endpoint=servers==null?settings:servers.getJSONObject(0);
        JSONObject stream=node.optJSONObject("streamSettings");
        String transport=stream==null?"":stream.optString("network");
        String protocol=node.optString("protocol");
        boolean udp=transport.equalsIgnoreCase("quic")||transport.equalsIgnoreCase("kcp")||
                protocol.toLowerCase(java.util.Locale.ROOT).startsWith("hysteria")||protocol.equalsIgnoreCase("wireguard");
        return new ServerLatency.Target(endpoint.getString("address"),udp?0:endpoint.getInt("port"));
    }
    ServerLatency.Result ping(String id) throws Exception {
        ServerLatency.Target target=target(id);
        return ServerLatency.measure(target.host,target.port);
    }

    private void toast(String message) { Toast.makeText(host(), message, Toast.LENGTH_LONG).show(); }

    // Always read the current file on the serial worker. Failed updates keep the previous group.
    private void load(String id, String input) { load(id, input, -1); }

    private void load(String id, String input, int deleteIndex) {
        busy = true;
        android.content.Context context = host().getApplicationContext();
        RayStore storage = new RayStore(context);
        if (id != null) toast("در حال بروزرسانی فهرست…");
        IO.execute(() -> {
            try {
                String newId = UUID.randomUUID().toString();
                if (id != null) RayProvider.update(context,id,newId,input,deleteIndex);
                JSONObject next = storage.read();
                Map<String,String> names = new LinkedHashMap<>();
                for (Iterator<String> it = next.keys(); it.hasNext();) {
                    String group = it.next();
                    JSONArray nodes = next.getJSONObject(group).getJSONArray("nodes");
                    for (int i=0; i<nodes.length(); i++)
                        names.put("ray:"+group+"/"+i,RayStore.label(nodes.getJSONObject(i),i));
                }
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (!isAdded()) return;
                    busy = false;

                    loaded=true;groups = next;
                    labels.clear();
                    labels.putAll(names);
                    host().rayChanged(id != null);
                    if (id != null && input != null && isResumed())
                        toast(next.optJSONObject(newId).optJSONArray("nodes").length()+" سرور معتبر اضافه شد");
                    checkDirty();
                });
            } catch (Exception | LinkageError error) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (!isAdded()) return;
                    busy = false;
                    toast("خواندن فهرست ناموفق بود. لینک، قالب ساب و اینترنت را بررسی کنید.");
                    checkDirty();
                });
            }
        });
    }

    void menu() {
        if (busy) { toast("لطفاً تا پایان عملیات صبر کنید"); return; }
        if (host().smartBusy() || host().vpnActive()) { toast("ابتدا اتصال فعلی را قطع کنید"); return; }
        if (groups.length()==0) { addLinks(); return; }
        List<String> ids = new ArrayList<>(), labels = new ArrayList<>();
        labels.add("＋  افزودن لینک یا ساب");
        for (Iterator<String> it = groups.keys(); it.hasNext();) {
            String id = it.next();
            JSONObject group = groups.optJSONObject(id);
            String url = group.optString("url");
            JSONArray nodes = group.optJSONArray("nodes");
            ids.add(id);
            labels.add((url.isEmpty() ? RayStore.label(nodes.optJSONObject(0), 0)
                    : android.net.Uri.parse(url).getHost()) + "  (" + nodes.length() + ")");
        }
        new AlertDialog.Builder(host()).setTitle("V2Ray  ·  Xray")
                .setItems(labels.toArray(new String[0]), (d,i) -> {
                    if (i == 0) addLinks(); else show(ids.get(i-1));
                }).setNeutralButton("تنظیمات ساب", (d,i) -> subscriptionSettings()).show();
    }

    private void subscriptionSettings() {
        int[] hours = {0, 1, 6, 12, 24};
        String[] options = {"خاموش", "هر ۱ ساعت", "هر ۶ ساعت", "هر ۱۲ ساعت", "هر ۲۴ ساعت"};
        int current = 2;
        for (int i=0; i<hours.length; i++) if (hours[i] == RayRefreshJob.hours(host())) current = i;
        final int[] choice = {current};
        new AlertDialog.Builder(host()).setTitle("آپدیت خودکار ساب")
                .setSingleChoiceItems(options, current, (d,i) -> choice[0] = i)
                .setNegativeButton("لغو", null)
                .setPositiveButton("ذخیره", (d,i) -> {
                    RayRefreshJob.setHours(host(), hours[choice[0]]);
                    toast(hours[choice[0]] == 0 ? "آپدیت خودکار خاموش شد" : "آپدیت خودکار فعال شد");
                }).show();
    }

    private void addLinks() {
        EditText text = new EditText(host());
        text.setHint("vless://…  ·  vmess://…\ntrojan://…  ·  ss://…\nhttps://…");
        text.setMaxLines(6);
        text.setSaveEnabled(false);
        text.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        text.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        AlertDialog dialog = new AlertDialog.Builder(host()).setTitle("لینک‌ها یا آدرس ساب HTTPS")
                .setMessage("VLESS، VMess، Trojan، Shadowsocks یا Subscription با آدرس HTTPS. هر لینک در یک خط؛ فهرست Base64 نیز پذیرفته می‌شود.")
                .setView(text).setNegativeButton("لغو", null)
                .setNeutralButton("تنظیمات ساب", (d,i) -> subscriptionSettings())
                .setPositiveButton("وارد کردن", (d,i) -> {
                    String input = text.getText().toString().trim();
                    if (!input.isEmpty()) load(UUID.randomUUID().toString(), input);
                }).create();
        dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }

    void manage(String key) {
        if (host().smartBusy() || host().vpnActive() || busy) { toast("ابتدا اتصال را قطع کنید"); return; }
        String[] parts = key.substring(4).split("/");
        String id = parts[0];
        int index = Integer.parseInt(parts[1]);
        JSONObject group = groups.optJSONObject(id);
        if (group == null) return;
        JSONObject node = group.optJSONArray("nodes").optJSONObject(index);
        if (node == null) return;
        new AlertDialog.Builder(host()).setTitle(RayStore.label(node, index))
                .setItems(new String[]{"انتخاب سرور", "مدیریت گروه یا اشتراک", "حذف همین سرور"}, (d,i) -> {
                    if (host().smartBusy() || host().vpnActive() || busy) return;
                    if (i == 0) host().selectProfile(key);
                    else if (i == 1) show(id);
                    else new AlertDialog.Builder(host())
                            .setMessage("سرور حذف شود؟ در اشتراک، بروزرسانی ممکن است آن را دوباره اضافه کند.")
                            .setNegativeButton("لغو", null)
                            .setPositiveButton("حذف", (a,b) -> load(id, null, index)).show();
                }).show();
    }

    private void show(String id) {
        JSONObject group = groups.optJSONObject(id);
        if (group == null) { toast("فهرست تغییر کرده؛ دوباره انتخاب کنید"); return; }
        JSONArray nodes = group.optJSONArray("nodes");
        String url = group.optString("url");
        String[] names = new String[nodes.length()];
        for (int i=0; i<names.length; i++) names[i] = RayStore.label(nodes.optJSONObject(i), i);
        String title = names.length + " سرور معتبر";
        if (!url.isEmpty()) {
            long updated = group.optLong("updatedAt", 0);
            TehranClock clock = new TehranClock();
            title += "\nآخرین آپدیت: " + (updated == 0 ? "ثبت نشده" : clock.date(updated) + "، " + clock.time(updated));
            if (group.optLong("attemptedAt", 0) > updated) title += "\nآخرین تلاش ناموفق؛ سرورها حفظ شدند";
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(host()).setTitle(title)
                .setItems(names, (d,i) -> {
                    if (host().smartBusy() || host().vpnActive()) return;
                    host().selectProfile("ray:" + id + "/" + i);
                }).setNegativeButton("بازگشت", (d,i) -> menu())
                .setNeutralButton("حذف", (d,i) -> new AlertDialog.Builder(host())
                        .setMessage("این گروه حذف شود؟").setNegativeButton("لغو", null)
                        .setPositiveButton("حذف", (a,b) -> load(id, null)).show());
        if (!url.isEmpty()) dialog.setPositiveButton("بروزرسانی", (d,i) -> load(id, url));
        dialog.show();
    }

    boolean permissionPending(){return pending!=null;}

    void connect() {
        if (busy || pending != null) return;
        if (selection()==null || !groups.has(selection().split("/")[0])) {
            toast("سرور را دوباره انتخاب کنید");
            menu();
            return;
        }
        pending = selection();
        Intent permission = VpnService.prepare(host());
        if (permission == null) onActivityResult(1, Activity.RESULT_OK, null);
        else startActivityForResult(permission, 1);
    }

    @Override public void onActivityResult(int request, int result, Intent data) {
        String key = pending;
        pending = null;
        if (result == Activity.RESULT_OK && key != null && key.equals(selection()) && !host().smartBusy() && !host().vpnActive())
            host().launchRay(key);
    }
}
