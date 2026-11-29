package org.stjr.srb2;

import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Locale;

public class GameFolderProvider extends DocumentsProvider {
	private static final String ROOT_ID = "srb2";
	private static final String GAME_FOLDER_NAME = "SRB2 v2.2";
	private static final String[] ROOT_COLUMNS = {
			Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY,
			Root.COLUMN_FLAGS, Root.COLUMN_ICON, Root.COLUMN_MIME_TYPES, Root.COLUMN_AVAILABLE_BYTES
	};
	private static final String[] DOCUMENT_COLUMNS = {
			Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
			Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED
	};

	static File getGameDirectory(Context context) {
		File[] media = context.getExternalMediaDirs();
		return media != null && media.length > 0 && media[0] != null
				? new File(media[0], GAME_FOLDER_NAME) : null;
	}

	private static String authority(Context context) {
		return context.getPackageName() + ".gamefiles";
	}

	static Uri getRootUri(Context context) {
		return DocumentsContract.buildRootUri(authority(context), ROOT_ID);
	}

	static void notifyFolderReady(Context context) {
		context.getContentResolver().notifyChange(DocumentsContract.buildRootsUri(authority(context)), null);
	}

	@Override
	public boolean onCreate() {
		return true;
	}

	private File rootDirectory() throws FileNotFoundException {
		File game = getGameDirectory(getContext());
		if (game != null) {
			try {
				File root = new File(game.getParentFile().getCanonicalFile(), GAME_FOLDER_NAME);
				if (root.isDirectory() && root.equals(root.getCanonicalFile()))
					return root;
			} catch (IOException error) {
				throw new FileNotFoundException(error.getMessage());
			}
		}
		throw new FileNotFoundException("The SRB2 folder is unavailable.");
	}

	private static boolean isSafeChild(File root, File file) {
		try {
			return file.getPath().startsWith(root.getPath() + File.separator)
					&& file.equals(file.getCanonicalFile());
		} catch (IOException error) {
			return false;
		}
	}

	private static File resolveDocument(File root, String documentId) throws FileNotFoundException {
		if (ROOT_ID.equals(documentId)) return root;
		String prefix = ROOT_ID + "/";
		if (documentId == null || !documentId.startsWith(prefix))
			throw new FileNotFoundException("Unknown SRB2 document.");
		File file = new File(root, documentId.substring(prefix.length()));
		if (!isSafeChild(root, file) || !(file.isFile() || file.isDirectory()))
			throw new FileNotFoundException("Unknown SRB2 document.");
		return file;
	}

	private static String documentId(File root, File file) {
		return root.equals(file) ? ROOT_ID : ROOT_ID + file.getPath().substring(root.getPath().length());
	}

	private static String mimeType(File file) {
		if (file.isDirectory()) return Document.MIME_TYPE_DIR;
		String name = file.getName();
		int extension = name.lastIndexOf('.');
		String type = extension < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(
				name.substring(extension + 1).toLowerCase(Locale.ROOT));
		return type == null ? "application/octet-stream" : type;
	}

	private static void addDocument(MatrixCursor result, File root, File file) {
		boolean directory = file.isDirectory();
		int flags = file.canWrite() ? (directory ? Document.FLAG_DIR_SUPPORTS_CREATE : Document.FLAG_SUPPORTS_WRITE) : 0;
		result.newRow()
				.add(Document.COLUMN_DOCUMENT_ID, documentId(root, file))
				.add(Document.COLUMN_DISPLAY_NAME, file.getName())
				.add(Document.COLUMN_MIME_TYPE, mimeType(file))
				.add(Document.COLUMN_FLAGS, flags)
				.add(Document.COLUMN_SIZE, directory ? null : file.length())
				.add(Document.COLUMN_LAST_MODIFIED, file.lastModified());
	}

	@Override
	public Cursor queryRoots(String[] projection) {
		MatrixCursor result = new MatrixCursor(projection == null ? ROOT_COLUMNS : projection);
		File root;
		try {
			root = rootDirectory();
		} catch (FileNotFoundException unavailable) {
			return result;
		}
		int flags = Root.FLAG_LOCAL_ONLY | Root.FLAG_SUPPORTS_IS_CHILD;
		if (root.canWrite()) flags |= Root.FLAG_SUPPORTS_CREATE;
		result.newRow()
				.add(Root.COLUMN_ROOT_ID, ROOT_ID)
				.add(Root.COLUMN_DOCUMENT_ID, ROOT_ID)
				.add(Root.COLUMN_TITLE, getContext().getString(R.string.app_name))
				.add(Root.COLUMN_SUMMARY, GAME_FOLDER_NAME)
				.add(Root.COLUMN_FLAGS, flags)
				.add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
				.add(Root.COLUMN_MIME_TYPES, "*/*")
				.add(Root.COLUMN_AVAILABLE_BYTES, root.getUsableSpace());
		return result;
	}

	@Override
	public Cursor queryDocument(String documentId, String[] projection) throws FileNotFoundException {
		File root = rootDirectory();
		File file = resolveDocument(root, documentId);
		MatrixCursor result = new MatrixCursor(projection == null ? DOCUMENT_COLUMNS : projection);
		addDocument(result, root, file);
		return result;
	}

	@Override
	public Cursor queryChildDocuments(String parentId, String[] projection, String sortOrder) throws FileNotFoundException {
		File root = rootDirectory();
		File parent = resolveDocument(root, parentId);
		File[] files = parent.listFiles();
		if (files == null) throw new FileNotFoundException("Could not read the SRB2 folder.");
		MatrixCursor result = new MatrixCursor(projection == null ? DOCUMENT_COLUMNS : projection);
		for (File file : files) {
			if (isSafeChild(root, file) && (file.isFile() || file.isDirectory()))
				addDocument(result, root, file);
		}
		result.setNotificationUri(getContext().getContentResolver(), childrenUri(parentId));
		return result;
	}

	@Override
	public boolean isChildDocument(String parentId, String childId) {
		try {
			File root = rootDirectory();
			File parent = resolveDocument(root, parentId);
			File child = resolveDocument(root, childId);
			return child.getPath().startsWith(parent.getPath() + File.separator);
		} catch (FileNotFoundException unavailable) {
			return false;
		}
	}

	@Override
	public ParcelFileDescriptor openDocument(String documentId, String mode, CancellationSignal signal) throws FileNotFoundException {
		if (signal != null) signal.throwIfCanceled();
		File file = resolveDocument(rootDirectory(), documentId);
		if (!file.isFile()) throw new FileNotFoundException("Select a file to open.");
		return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode));
	}

	private Uri childrenUri(String parentId) {
		return DocumentsContract.buildChildDocumentsUri(authority(getContext()), parentId);
	}

	@Override
	public String createDocument(String parentId, String mimeType, String name) throws FileNotFoundException {
		File root = rootDirectory();
		File parent = resolveDocument(root, parentId);
		if (!parent.isDirectory() || name == null || name.isEmpty()
				|| name.contains("/") || name.equals(".") || name.equals(".."))
			throw new FileNotFoundException("Invalid SRB2 file name.");
		File file = new File(parent, name);
		if (!isSafeChild(root, file)) throw new FileNotFoundException("Invalid SRB2 file name.");
		try {
			if (!(Document.MIME_TYPE_DIR.equals(mimeType) ? file.mkdir() : file.createNewFile()))
				throw new IOException("Could not create " + name + ".");
		} catch (IOException error) {
			throw new FileNotFoundException(error.getMessage());
		}
		getContext().getContentResolver().notifyChange(childrenUri(parentId), null);
		return documentId(root, file);
	}
}
