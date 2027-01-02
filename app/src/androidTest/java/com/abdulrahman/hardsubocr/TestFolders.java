package com.abdulrahman.hardsubocr;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * 3.0.52: a folder the app reaches as it reaches the one a person picks (the Storage Access Framework), without a picker on
 * the screen: the test package's own files. {@link Key} lets the app in. In Java: this process has none of the app's classes,
 * Kotlin's library among them.
 */
public class TestFolders extends DocumentsProvider {
    static final String AUTHORITY = "com.abdulrahman.hardsubocr.test.folders";
    private static final String TOP = "root";
    private static final String[] DOCUMENT = {
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS
    };

    /** Grants the package named by the call's argument the whole tree. */
    public static class Key extends ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public Bundle call(String method, String arg, Bundle extras) {
            Uri tree = DocumentsContract.buildTreeDocumentUri(AUTHORITY, TOP);
            getContext().grantUriPermission(arg, tree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
            Bundle b = new Bundle();
            b.putString("tree", tree.toString());
            return b;
        }
        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }

    @Override public boolean onCreate() { return true; }

    private File top() {
        File f = new File(getContext().getFilesDir(), "tree");
        f.mkdirs();
        return f;
    }

    private File file(String id) {
        return id.equals(TOP) ? top() : new File(top(), id.substring(TOP.length() + 1));
    }

    private void add(MatrixCursor c, String id, File f) {
        MatrixCursor.RowBuilder r = c.newRow();
        String name = f.getName();
        r.add(Document.COLUMN_DOCUMENT_ID, id);
        r.add(Document.COLUMN_DISPLAY_NAME, id.equals(TOP) ? "tree" : name);
        r.add(Document.COLUMN_MIME_TYPE, f.isDirectory() ? Document.MIME_TYPE_DIR : name.endsWith(".jpeg") ? "image/jpeg" : name.endsWith(".png") ? "image/png" : "application/octet-stream");
        r.add(Document.COLUMN_SIZE, f.length());
        r.add(Document.COLUMN_LAST_MODIFIED, f.lastModified());
        r.add(Document.COLUMN_FLAGS, f.isDirectory() ? Document.FLAG_DIR_SUPPORTS_CREATE | Document.FLAG_SUPPORTS_DELETE : Document.FLAG_SUPPORTS_WRITE | Document.FLAG_SUPPORTS_DELETE);
    }

    @Override public Cursor queryRoots(String[] projection) {
        MatrixCursor c = new MatrixCursor(new String[] {Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS, Root.COLUMN_ICON});
        c.newRow().add(Root.COLUMN_ROOT_ID, TOP).add(Root.COLUMN_DOCUMENT_ID, TOP).add(Root.COLUMN_TITLE, "tree")
            .add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE | Root.FLAG_SUPPORTS_IS_CHILD).add(Root.COLUMN_ICON, android.R.drawable.ic_menu_gallery);
        return c;
    }

    @Override public Cursor queryDocument(String id, String[] projection) throws FileNotFoundException {
        File f = file(id);
        if (!f.exists()) throw new FileNotFoundException(id);
        MatrixCursor c = new MatrixCursor(projection == null ? DOCUMENT : projection);
        add(c, id, f);
        return c;
    }

    @Override public Cursor queryChildDocuments(String parent, String[] projection, String order) {
        MatrixCursor c = new MatrixCursor(projection == null ? DOCUMENT : projection);
        File[] all = file(parent).listFiles();
        if (all != null) for (File f : all) add(c, parent + "/" + f.getName(), f);
        return c;
    }

    @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.parseMode(mode));
    }

    @Override public String createDocument(String parent, String mime, String name) throws FileNotFoundException {
        File f = new File(file(parent), name);
        try {
            if (Document.MIME_TYPE_DIR.equals(mime) ? !f.mkdir() : !f.createNewFile()) throw new FileNotFoundException(name);
        } catch (IOException e) {
            throw new FileNotFoundException(name + ": " + e.getMessage());
        }
        return parent + "/" + name;
    }

    @Override public void deleteDocument(String id) {
        remove(file(id));
    }

    private void remove(File f) {
        File[] all = f.listFiles();
        if (all != null) for (File x : all) remove(x);
        f.delete();
    }

    @Override public boolean isChildDocument(String parent, String id) {
        return id.equals(parent) || id.startsWith(parent + "/");
    }

    @Override public String getDocumentType(String id) {
        File f = file(id);
        return f.isDirectory() ? Document.MIME_TYPE_DIR : f.getName().endsWith(".jpeg") ? "image/jpeg" : "application/octet-stream";
    }
}
