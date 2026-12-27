package com.mohammed.ideplus;

import android.app.Activity;
import android.app.ProgressDialog;
import android.os.AsyncTask;
import android.os.Bundle;
import android.graphics.Color;
import android.view.View;
import android.widget.*;
import java.io.File;

public class BuildManagerActivity extends Activity {
    private Spinner projects, variant;
    private EditText repository, token;
    private TextView status;
    private Button build;
    private File[] projectFiles;
    private ProgressDialog dialog;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setPadding(24,24,24,24);page.setBackgroundColor(Color.rgb(11,18,32));
        ScrollView scroll=new ScrollView(this);scroll.addView(page);
        TextView back=label("‹  IDE PLUS",15,Color.rgb(59,130,246),true);page.addView(back);back.setOnClickListener(v->finish());
        page.addView(label("Build Manager",27,Color.WHITE,true));
        page.addView(label("Build Android projects remotely with GitHub Actions.",14,0xff94a3b8,false));
        page.addView(label("SELECT PROJECT",12,0xff94a3b8,true));
        projects=new Spinner(this);page.addView(projects);
        page.addView(label("BUILD VARIANT",12,0xff94a3b8,true));
        variant=new Spinner(this);variant.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Debug","Release"}));page.addView(variant);
        page.addView(label("GITHUB REPOSITORY (owner/name)",12,0xff94a3b8,true));
        repository=new EditText(this);repository.setSingleLine(true);repository.setText("Mohmmedgethup/IDE-PLUS");repository.setHint("owner/repository");page.addView(repository);
        page.addView(label("GITHUB TOKEN",12,0xff94a3b8,true));
        token=new EditText(this);token.setSingleLine(true);token.setHint("Token with Contents: Read and write, Actions: Read and write");token.setInputType(129);page.addView(token);
        TextView note=label("Your token is used only for this build session and is not saved by IDE PLUS. The selected project is uploaded to ideplus-projects/ in the repository.",12,0xff94a3b8,false);page.addView(note);
        build=new Button(this);build.setText("Build APK");page.addView(build);
        status=label("Ready. Choose a project and enter your GitHub token.",13,Color.WHITE,false);page.addView(status);
        setContentView(scroll);loadProjects();
        build.setOnClickListener(v->startBuild());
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
        String type=variant.getSelectedItem().toString().toLowerCase();
        build.setEnabled(false);dialog=new ProgressDialog(this);dialog.setMessage("Preparing remote build…");dialog.setCancelable(false);dialog.show();
        new AsyncTask<Void,String,String>(){
            Exception error;
            protected String doInBackground(Void...v){
                try{return new RemoteBuildClient(repo,secret,msg->publishProgress(msg)).build(projectFiles[projects.getSelectedItemPosition()],type);}
                catch(Exception e){error=e;return null;}
            }
            protected void onProgressUpdate(String...m){if(dialog!=null&&dialog.isShowing())dialog.setMessage(m[0]);status.setText(m[0]);}
            protected void onPostExecute(String path){
                if(dialog!=null)dialog.dismiss();build.setEnabled(true);token.setText("");
                if(path==null){status.setText("Build error: "+(error==null?"Unknown error":error.getMessage()));new android.app.AlertDialog.Builder(BuildManagerActivity.this).setTitle("Build failed").setMessage(status.getText()).setPositiveButton("OK",null).show();}
                else {status.setText("APK ready: "+path);new android.app.AlertDialog.Builder(BuildManagerActivity.this).setTitle("Build successful").setMessage("APK saved to:\n"+path+"\n\nYou can install it from your file manager.").setPositiveButton("OK",null).show();}
            }
        }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,1);t.setPadding(0,dp(8),0,dp(8));return t;}
    private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
}