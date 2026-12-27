package com.mohammed.ideplus;

import android.content.Context;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public class RemoteBuildClient {
    public interface Progress { void update(String message); }
    private final String owner, repo, token;
    private final Progress progress;
    private static final String API = "https://api.github.com";
    public RemoteBuildClient(String fullRepo, String token, Progress progress) {
        String[] p = fullRepo.trim().split("/");
        if (p.length != 2) throw new IllegalArgumentException("Repository must be owner/name");
        this.owner=p[0]; this.repo=p[1]; this.token=token.trim(); this.progress=progress;
    }
    private JSONObject request(String method, String path, JSONObject body) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(API+path).openConnection();
        c.setRequestMethod(method); c.setConnectTimeout(20000); c.setReadTimeout(30000);
        c.setRequestProperty("Accept","application/vnd.github+json");
        c.setRequestProperty("Authorization","Bearer "+token);
        c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
        if(body!=null){ c.setDoOutput(true); c.setRequestProperty("Content-Type","application/json; charset=utf-8");
            OutputStream o=c.getOutputStream(); o.write(body.toString().getBytes("UTF-8")); o.close(); }
        int code=c.getResponseCode();
        InputStream in=(code>=200&&code<300)?c.getInputStream():c.getErrorStream();
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        if(in!=null){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);in.close();}
        String response=new String(out.toByteArray(),"UTF-8"); c.disconnect();
        if(code<200||code>=300) throw new IOException("GitHub API "+code+": "+response);
        return response.length()==0?new JSONObject():new JSONObject(response);
    }
    public String build(File project, String variant) throws Exception {
        if(!project.isDirectory()||!new File(project,".ideplus-project").isFile()) throw new IOException("Select a valid IDE PLUS project.");
        progress.update("Connecting to GitHub…");
        JSONObject ref=request("GET","/repos/"+owner+"/"+repo+"/git/ref/heads/main",null);
        String parent=ref.getJSONObject("object").getString("sha");
        JSONObject commit=request("GET","/repos/"+owner+"/"+repo+"/git/commits/"+parent,null);
        String baseTree=commit.getJSONObject("tree").getString("sha");
        List<JSONObject> entries=new ArrayList<>();
        List<File> files=new ArrayList<>(); collect(project,files);
        if(files.isEmpty()) throw new IOException("The project has no files.");
        int i=0;
        for(File f:files){
            i++; progress.update("Uploading project files "+i+"/"+files.size()+"…");
            String rel=f.getAbsolutePath().substring(project.getAbsolutePath().length()+1).replace(File.separatorChar,'/');
            byte[] bytes=read(f);
            JSONObject blob=new JSONObject().put("content",Base64.encodeToString(bytes,Base64.NO_WRAP)).put("encoding","base64");
            JSONObject created=request("POST","/repos/"+owner+"/"+repo+"/git/blobs",blob);
            entries.add(new JSONObject().put("path","ideplus-projects/"+project.getName()+"/"+rel)
                .put("mode","100644").put("type","blob").put("sha",created.getString("sha")));
        }
        progress.update("Committing project to GitHub…");
        JSONObject treeBody=new JSONObject().put("base_tree",baseTree).put("tree",new JSONArray(entries));
        String tree=request("POST","/repos/"+owner+"/"+repo+"/git/trees",treeBody).getString("sha");
        JSONObject commitBody=new JSONObject().put("message","IDE PLUS: upload "+project.getName()+" for remote build").put("tree",tree).put("parents",new JSONArray().put(parent));
        String newCommit=request("POST","/repos/"+owner+"/"+repo+"/git/commits",commitBody).getString("sha");
        request("PATCH","/repos/"+owner+"/"+repo+"/git/refs/heads/main",new JSONObject().put("sha",newCommit));
        progress.update("Starting "+variant+" build…");
        JSONObject inputs=new JSONObject().put("project_path","ideplus-projects/"+project.getName()).put("build_variant",variant);
        request("POST","/repos/"+owner+"/"+repo+"/actions/workflows/android.yml/dispatches",
            new JSONObject().put("ref","main").put("inputs",inputs));
        progress.update("Waiting for GitHub Actions…");
        String runId=null;
        for(int n=0;n<90;n++){
            Thread.sleep(5000);
            JSONObject runs=request("GET","/repos/"+owner+"/"+repo+"/actions/workflows/android.yml/runs?event=workflow_dispatch&branch=main&per_page=10",null);
            JSONArray arr=runs.getJSONArray("workflow_runs");
            for(int k=0;k<arr.length();k++){
                JSONObject r=arr.getJSONObject(k);
                if(r.getString("head_sha").equals(newCommit)){runId=r.getString("id");break;}
            }
            if(runId!=null){
                JSONObject r=request("GET","/repos/"+owner+"/"+repo+"/actions/runs/"+runId,null);
                String status=r.getString("status");
                if("completed".equals(status)){
                    if(!"success".equals(r.optString("conclusion"))) throw new IOException("Build failed. Open GitHub Actions run: "+r.optString("html_url"));
                    break;
                }
                runId=null;
            }
            progress.update("Build is running… ("+(n+1)+"/90)");
        }
        if(runId==null) throw new IOException("Build is still running or no run was detected. Check GitHub Actions in your repository.");
        JSONObject artifacts=request("GET","/repos/"+owner+"/"+repo+"/actions/runs/"+runId+"/artifacts",null);
        JSONArray list=artifacts.getJSONArray("artifacts");
        if(list.length()==0) throw new IOException("Build completed but no APK artifact was uploaded.");
        String artifactId=list.getJSONObject(0).getString("id");
        progress.update("Downloading APK artifact…");
        File folder=new File(project.getParentFile(),"../Builds"); folder.mkdirs();
        File zip=new File(folder,project.getName()+"-"+variant+".zip");
        download("/repos/"+owner+"/"+repo+"/actions/artifacts/"+artifactId+"/zip",zip);
        File apk=unzipApk(zip,folder);
        if(apk==null) throw new IOException("The artifact did not contain an APK file.");
        return apk.getAbsolutePath();
    }
    private void collect(File dir,List<File> out) throws IOException {
        File[] children=dir.listFiles(); if(children==null)return;
        for(File f:children){
            String n=f.getName();
            if(f.isDirectory()){
                if(n.equals(".git")||n.equals(".gradle")||n.equals("build"))continue;
                collect(f,out);
            } else if(!n.equals("local.properties")&&!n.endsWith(".keystore")&&!n.endsWith(".jks")) out.add(f);
        }
    }
    private byte[] read(File f)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();InputStream in=new FileInputStream(f);
        byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);in.close();return out.toByteArray();
    }
    private void download(String path,File dest)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(API+path).openConnection();
        c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/vnd.github+json");
        c.setInstanceFollowRedirects(true);InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(dest);
        byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.close();in.close();c.disconnect();
    }
    private File unzipApk(File zip,File folder)throws Exception{
        java.util.zip.ZipInputStream in=new java.util.zip.ZipInputStream(new FileInputStream(zip));
        java.util.zip.ZipEntry e;File result=null;byte[] b=new byte[8192];
        while((e=in.getNextEntry())!=null){
            if(!e.isDirectory()&&e.getName().endsWith(".apk")){
                result=new File(folder,new File(e.getName()).getName());FileOutputStream out=new FileOutputStream(result);
                int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.close();break;
            }
        }
        in.close();return result;
    }
}