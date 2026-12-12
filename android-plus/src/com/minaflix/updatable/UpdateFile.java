package com.minaflix.updatable;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/** A read grant is issued to Android for exactly one verified file. */
public final class UpdateFile extends ContentProvider {
    public static final String AUTHORITY=UpdateManifest.PACKAGE+".install";
    public static final String TYPE="application/vnd.android.package-archive";
    @Override public boolean onCreate(){return true;}
    static File folder(Context context){return new File(context.getCacheDir(),"signed-updates");}
    static Uri uri(String sha){return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(sha+".apk").build();}
    private File resolve(Uri uri){
        String last=uri.getLastPathSegment();
        if(!AUTHORITY.equals(uri.getAuthority())||last==null||!last.matches("[0-9a-f]{64}[.]apk")||
              !uri(last.substring(0,64)).equals(uri))throw new SecurityException("Unsupported path");
        return new File(folder(getContext()),last);
    }
    @Override public String getType(Uri uri){resolve(uri);return TYPE;}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        if(!"r".equals(mode))throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(resolve(uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
        File f=resolve(uri);
        String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
        MatrixCursor cursor=new MatrixCursor(cols);
        if(f.isFile()){
            MatrixCursor.RowBuilder row=cursor.newRow();
            for(String col:cols){
                if(OpenableColumns.DISPLAY_NAME.equals(col))row.add("MinaFlix-Plus.apk");
                else if(OpenableColumns.SIZE.equals(col))row.add(f.length());
                else row.add(null);
            }
        }
        return cursor;
    }
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
}
