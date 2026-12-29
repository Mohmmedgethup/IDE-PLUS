package com.mohammed.ideplus;

import android.app.Activity;
import android.app.ProgressDialog;
import android.os.AsyncTask;
import android.os.Bundle;
import android.graphics.Color;
import android.content.Intent;
import android.net.Uri;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class BuildManagerActivity extends Activity {
    private Spinner projects, variant;
    private EditText repository, token;
    private TextView status, history;
    private Button build, install;
    private File[] projectFiles;
    private ProgressDialog dialog;
    private File latestApk;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setPadding(dp(20),dp(22),dp(20),dp(26));page.setBackgroundColor(Color.rgb(11,18,32));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(page);
        LinearLayout topBar=new LinearLayout(this);topBar.setOrientation(LinearLayout.HORIZONTAL);topBar.setGravity(android.view.Gravity.CENTER_VERTICAL);page.addView(topBar,new LinearLayout.LayoutParams(-1,dp(48)));
        TextView back=label("‹",30,Color.WHITE,true);back.setGravity(android.view.Gravity.CENTER);back.setBackground(round(Color.rgb(23,35,56),dp(24)));topBar.addView(back,new LinearLayout.LayoutParams(dp(46),dp(46)));back.setOnClickListener(v->finish());
        TextView brand=label("IDE PLUS",14,Color.rgb(59,130,246),true);LinearLayout.LayoutParams brandParams=new LinearLayout.LayoutParams(-2,-2);brandParams.leftMargin=dp(12);topBar.addView(brand,brandParams);
        TextView screenTitle=label("Build Manager",27,Color.WHITE,true);LinearLayout.LayoutParams screenTitleParams=new LinearLayout.LayoutParams(-1,-2);screenTitleParams.topMargin=dp(22);page.addView(screenTitle,screenTitleParams);
        page.addView(label("Build Android projects remotely with GitHub Actions.",14,0xff94a3b8,false));
        page.addView(label("SELECT PROJECT",12,0xff94a3b8,true));
        projects=new Spinner(this);styleSpinner(projects);page.addView(projects);
        page.addView(label("BUILD VARIANT",12,0xff94a3b8,true));
        variant=new Spinner(this);variant.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Debug","Release"}));styleSpinner(variant);page.addView(variant);
        page.addView(label("GITHUB REPOSITORY (owner/name)",12,0xff94a3b8,true));
        repository=new EditText(this);repository.setSingleLine(true);repository.setText("Mohmmedgethup/IDE-PLUS");repository.setHint("owner/repository");styleInput(repository);page.addView(repository);
        page.addView(label("GITHUB TOKEN",12,0xff94a3b8,true));
        token=new EditText(this);token.setSingleLine(true);token.setHint("Contents: Read and write; Actions: Read and write");token.setInputType(129);styleInput(token);page.addView(token);
        page.addView(label("Token is used only for this build session and is not saved. Project files are uploaded to ideplus-projects/ in the selected repository.",12,0xff94a3b8,false));
        build=new Button(this);build.setText("Build APK");build.setAllCaps(false);build.setTextSize(15);build.setTextColor(Color.WHITE);build.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(59,130,246)));page.addView(build,new LinearLayout.LayoutParams(-1,dp(52)));
        install=new Button(this);install.setText("Install latest APK");install.setAllCaps(false);install.setTextColor(Color.WHITE);install.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(30,41,59)));install.setEnabled(false);page.addView(install,new LinearLayout.LayoutParams(-1,dp(50)));
        status=label("Ready. Choose a project and enter your GitHub token.",13,Color.WHITE,false);status.setBackground(round(Color.rgb(23,35,56),dp(12)));status.setPadding(dp(14),dp(12),dp(14),dp(12));page.addView(status);
        page.addView(label("BUILD HISTORY",17,Color.WHITE,true));
        history=label("",12,0xffcbd5e1,false);history.setBackground(round(Color.rgb(23,35,56),dp(12)));history.setPadding(dp(14),dp(12),dp(14),dp(12));page.addView(history);loadHistory();
        setContentView(scroll);loadProjects();
        build.setOnClickListener(v->startBuild());
        install.setOnClickListener(v->installLatest());
    }
    private void loadProjects(){
        File root=getExternalFilesDir("IDE_PLUS/Projects");if(root==null)root=new File(getFilesDir(),"IDE_PLUS/Projects");
        File[] all=root.exists()?root.listFiles():null;java.util.ArrayList<File> valid=new java.util.ArrayList<>();
        if(all!=null)for(File f:all)if(f.isDirectory()&&new File(f,".ideplus-project").isFile())valid.add(f);
        projectFiles=valid.toArray(new File[0]);String[] names=new String[projectFiles.length];
        for(int i=0;i<names.length;i++)names[i]=projectFiles[i].getName();
        projects.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,names));
        if(names.length==0){status.setText("No projects found. Create a project first.");build.setEnabled(false);}
    }
    private void startBuild(){
        if(projectFiles.length==0)return;
        String repo=repository.getText().toString().trim(),secret=token.getText().toString().trim();
        if(!repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")){repository.setError("Use owner/repository");return;}
        if(secret.length()==0){token.setError("Enter a GitHub token");return;}
        final File selected=projectFiles[projects.getSelectedItemPosition()];
        final String type=variant.getSelectedItem().toString().toLowerCase(Locale.US);
        build.setEnabled(false);install.setEnabled(false);
        dialog=new ProgressDialog(this);dialog.setMessage("Preparing remote build…");dialog.setCancelable(false);dialog.show();
        new AsyncTask<Void,String,String>(){
            Exception error;
            protected String doInBackground(Void...v){
                try{return new RemoteBuildClient(repo,secret,msg->publishProgress(msg)).build(selected,type);}
                catch(Exception e){error=e;return null;}
            }
            protected void onProgressUpdate(String...m){if(dialog!=null&&dialog.isShowing())dialog.setMessage(m[0]);status.setText(m[0]);}
            protected void onPostExecute(String path){
                if(dialog!=null)dialog.dismiss();build.setEnabled(true);token.setText("");
                if(path==null){
                    String message=error==null?"Unknown error":error.getMessage();
                    status.setText("Build error: "+message);
                    addHistory(selected.getName(),type,"FAILED — "+message);
                    new android.app.AlertDialog.Builder(BuildManagerActivity.this).setTitle("Build failed").setMessage(message).setPositiveButton("OK",null).show();
                } else {
                    latestApk=new File(path);install.setEnabled(latestApk.isFile());
                    status.setText("APK ready: "+path);
                    addHistory(selected.getName(),type,"SUCCESS — "+path);
                    new android.app.AlertDialog.Builder(BuildManagerActivity.this).setTitle("Build successful").setMessage("APK saved to:\n"+path).setPositiveButton("Install", (d,w)->installLatest()).setNegativeButton("Close",null).show();
                }
            }
        }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }
    private void installLatest(){
        if(latestApk==null||!latestApk.isFile()){status.setText("No APK is available to install.");return;}
        try{
            Uri uri=FileProvider.getUriForFile(this,getPackageName()+".fileprovider",latestApk);
            Intent intent=new Intent(Intent.ACTION_INSTALL_PACKAGE);
            intent.setData(uri);intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        }catch(Exception e){status.setText("Unable to open installer: "+e.getMessage());}
    }
    private void addHistory(String project,String type,String result){
        String line=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.US).format(new Date())+" | "+project+" | "+type.toUpperCase(Locale.US)+" | "+result;
        String old=getPreferences(MODE_PRIVATE).getString("build_history","");
        String updated=line+(old.length()==0?"":"\n"+old);
        String[] lines=updated.split("\n");StringBuilder limited=new StringBuilder();
        for(int i=0;i<Math.min(10,lines.length);i++){if(i>0)limited.append('\n');limited.append(lines[i]);}
        getPreferences(MODE_PRIVATE).edit().putString("build_history",limited.toString()).apply();
        loadHistory();
    }
    private void loadHistory(){if(history!=null){String value=getPreferences(MODE_PRIVATE).getString("build_history","No builds yet.");history.setText(value);}}
    private void styleSpinner(Spinner spinner){
        spinner.setPadding(dp(12),dp(8),dp(12),dp(8));
        spinner.setBackground(round(Color.rgb(23,35,56),dp(12)));
    }
    private void styleInput(EditText input){
        input.setTextColor(Color.WHITE);input.setHintTextColor(0xff94a3b8);
        input.setBackground(round(Color.rgb(23,35,56),dp(12)));
        input.setPadding(dp(14),dp(12),dp(14),dp(12));
    }
    private android.graphics.drawable.GradientDrawable round(int color,int radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
        d.setColor(color);d.setCornerRadius(radius);d.setStroke(dp(1),0xff26364f);return d;
    }
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,1);t.setPadding(0,dp(8),0,dp(8));return t;}
    private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
}