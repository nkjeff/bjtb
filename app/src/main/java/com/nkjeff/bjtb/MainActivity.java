package com.nkjeff.bjtb;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final UUID SERVICE = UUID.fromString("2c7e3b10-8f4a-4c42-9a31-8d8a4b7e1101");
    private NotesDb db;
    private LinearLayout root, list;
    private BluetoothAdapter adapter;
    private volatile boolean listening=false;
    private BluetoothServerSocket serverSocket;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        db=new NotesDb(this);
        adapter=BluetoothAdapter.getDefaultAdapter();
        buildUi();
        refresh();
    }
    private TextView text(String value,int size) {
        TextView t=new TextView(this); t.setText(value); t.setTextColor(Color.WHITE);
        t.setTextSize(size); t.setPadding(16,14,16,14); return t;
    }
    private Button button(String label,Runnable action) {
        Button b=new Button(this); b.setText(label); b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff252525));
        b.setOnClickListener(v->action.run()); return b;
    }
    private void buildUi() {
        root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK);
        TextView heading=text("笔记",22); heading.setGravity(Gravity.CENTER_VERTICAL); root.addView(heading);
        LinearLayout actions=new LinearLayout(this);
        actions.addView(button("新建笔记",()->edit(null,"","")),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button("等待蓝牙同步",()->startServer()),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button("连接已配对设备",()->chooseDevice()),new LinearLayout.LayoutParams(0,-2,1));
        root.addView(actions);
        ScrollView scroll=new ScrollView(this);
        list=new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
    }
    private void refresh() {
        list.removeAllViews();
        try (android.database.Cursor c=db.visibleNotes()) {
            if(c.getCount()==0) list.addView(text("暂无笔记",15));
            while(c.moveToNext()) {
                String id=c.getString(0), title=c.getString(1), body=c.getString(2);
                LinearLayout item=new LinearLayout(this); item.setOrientation(LinearLayout.HORIZONTAL);
                TextView label=text(title.isEmpty()?"无标题":title+"\n"+body,16);
                label.setMaxLines(3); item.addView(label,new LinearLayout.LayoutParams(0,-2,1));
                item.setOnClickListener(v->edit(id,title,body));
                item.addView(button("删除",()->new AlertDialog.Builder(this).setMessage("删除这条笔记？")
                    .setNegativeButton("取消",null).setPositiveButton("删除",(d,w)->{
                        db.delete(id,System.currentTimeMillis()); refresh();
                    }).show()));
                list.addView(item);
                View line=new View(this); line.setBackgroundColor(0xff333333);
                list.addView(line,new LinearLayout.LayoutParams(-1,1));
            }
        }
    }
    private void edit(String id,String oldTitle,String oldBody) {
        LinearLayout box=new LinearLayout(this); box.setPadding(20,8,20,8); box.setOrientation(LinearLayout.VERTICAL);
        EditText title=new EditText(this); title.setSingleLine(true); title.setHint("标题"); title.setText(oldTitle);
        EditText body=new EditText(this); body.setHint("内容"); body.setMinLines(5); body.setGravity(Gravity.TOP); body.setText(oldBody);
        box.addView(title); box.addView(body);
        new AlertDialog.Builder(this).setTitle(id==null?"新建笔记":"编辑笔记").setView(box)
            .setNegativeButton("取消",null).setPositiveButton("保存",(d,w)->{
                String noteId=id==null?UUID.randomUUID().toString():id;
                db.save(noteId,title.getText().toString(),body.getText().toString(),System.currentTimeMillis());
                refresh();
            }).show();
    }
    private boolean permission() {
        if(Build.VERSION.SDK_INT>=31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},20); return false;
        }
        return true;
    }
    @Override public void onRequestPermissionsResult(int request,String[] p,int[] results) {
        super.onRequestPermissionsResult(request,p,results);
        if(request==20 && results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this,"蓝牙权限已允许，请重新点击同步按钮",Toast.LENGTH_SHORT).show();
    }
    private void chooseDevice() {
        if(adapter==null){toast("此设备不支持蓝牙");return;}
        if(!permission()) return;
        if(!adapter.isEnabled()){toast("请先在系统设置中打开蓝牙");return;}
        try {
            Set<BluetoothDevice> devices=adapter.getBondedDevices();
            if(devices.isEmpty()){toast("请先在系统蓝牙设置中与另一台设备配对");return;}
            BluetoothDevice[] values=devices.toArray(new BluetoothDevice[0]);
            String[] names=new String[values.length];
            for(int i=0;i<values.length;i++) names[i]=values[i].getName()+"\n"+values[i].getAddress();
            new AlertDialog.Builder(this).setTitle("选择已配对设备").setItems(names,(d,which)->connect(values[which])).setNegativeButton("取消",null).show();
        } catch(SecurityException e){toast("缺少蓝牙权限");}
    }
    private void connect(BluetoothDevice device) {
        new Thread(()->{
            try(BluetoothSocket socket=device.createRfcommSocketToServiceRecord(SERVICE)) {
                socket.connect(); exchange(socket,true);
                runOnUiThread(()->{toast("蓝牙同步完成");refresh();});
            } catch(Exception e){runOnUiThread(()->toast("连接失败："+e.getMessage()));}
        }).start();
    }
    private void startServer() {
        if(adapter==null){toast("此设备不支持蓝牙");return;}
        if(!permission()) return;
        if(!adapter.isEnabled()){toast("请先打开蓝牙");return;}
        if(listening){toast("已在等待连接");return;}
        listening=true;
        toast("正在等待已配对设备连接");
        new Thread(()->{
            try {
                serverSocket=adapter.listenUsingRfcommWithServiceRecord("BJTB Notes",SERVICE);
                try(BluetoothSocket socket=serverSocket.accept()) {
                    exchange(socket,false);
                    runOnUiThread(()->{toast("蓝牙同步完成");refresh();});
                }
            } catch(Exception e){runOnUiThread(()->toast("等待失败："+e.getMessage()));}
            finally {listening=false; try{if(serverSocket!=null)serverSocket.close();}catch(Exception ignored){}}
        }).start();
    }
    private void exchange(BluetoothSocket socket,boolean client) throws Exception {
        DataInputStream in=new DataInputStream(socket.getInputStream());
        DataOutputStream out=new DataOutputStream(socket.getOutputStream());
        if(client) {
            write(out,db.exportAll().toString());
            db.merge(new JSONArray(read(in)));
        } else {
            db.merge(new JSONArray(read(in)));
            write(out,db.exportAll().toString());
        }
    }
    private void write(DataOutputStream out,String value)throws IOException {
        byte[] bytes=value.getBytes("UTF-8"); out.writeInt(bytes.length); out.write(bytes); out.flush();
    }
    private String read(DataInputStream in)throws IOException {
        int n=in.readInt(); if(n<0||n>8*1024*1024) throw new IOException("数据长度异常");
        byte[] b=new byte[n]; in.readFully(b); return new String(b,"UTF-8");
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override protected void onDestroy(){super.onDestroy();try{if(serverSocket!=null)serverSocket.close();}catch(Exception ignored){} db.close();}
}