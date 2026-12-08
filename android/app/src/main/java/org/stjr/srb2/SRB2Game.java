package org.stjr.srb2;

import org.libsdl.app.SDLActivity;
import org.libsdl.app.SDLControllerManager;
import org.stjr.srb2.touch.MasterControls;
import org.stjr.srb2.touch.TouchLayoutEditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.util.LruCache;
import android.view.Display;
import android.view.MotionEvent;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.WindowManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

public class SRB2Game extends SDLActivity {
	private boolean nativeShutdownPending;
	private TouchLayoutEditor touchEditor;

	@Override
	protected String[] getLibraries() {
		return new String[] {"SDL3", "SDL3_mixer", "main"};
	}

	public String getGameDirectory() {
		File[] mediaDirs = getExternalMediaDirs();
		if (mediaDirs != null && mediaDirs.length > 0 && mediaDirs[0] != null)
			return new File(mediaDirs[0], "SRB2 v2.2").getAbsolutePath();
		return null;
	}

	public void editTouchLayout() {
		runOnUiThread(() -> {
			if (touchEditor != null || mLayout == null || masterTouchClass == null) return;
			masterTouchClass.suspendTouches();
			touchEditor = new TouchLayoutEditor(this, masterTouchClass.getButtonSize(),
				masterTouchClass.usesNewButtonLook(), () -> {
				mLayout.removeView(touchEditor);
				touchEditor = null;
				masterTouchClass.reloadLayout();
				masterTouchClass.setVisibility(android.view.View.VISIBLE);
				SDLActivity.setWindowStyle(true);
			});
			masterTouchClass.setVisibility(android.view.View.INVISIBLE);
			mLayout.addView(touchEditor, new android.widget.RelativeLayout.LayoutParams(-1, -1));
			touchEditor.requestFocus();
		});
	}

	@Override
	public void onBackPressed() {
		if (touchEditor != null) {
			touchEditor.cancel();
			return;
		}
		// Hardware/system Back still opens the menu if its gameplay button is hidden.
		SDLActivity.onNativeKeyDown(KeyEvent.KEYCODE_ESCAPE);
		SDLActivity.onNativeKeyUp(KeyEvent.KEYCODE_ESCAPE);
	}

	private static final java.util.Map<String, Integer> heldTouchActions = new java.util.HashMap<>();
	private static native void nativeTouchAction(String action, boolean down);

	public static void sendTouchAction(String action, boolean down) {
		int oldCount = heldTouchActions.getOrDefault(action, 0);
		if (down) {
			heldTouchActions.put(action, oldCount + 1);
			if (oldCount == 0) nativeTouchAction(action, true);
		} else if (oldCount == 1) {
			heldTouchActions.remove(action);
			nativeTouchAction(action, false);
		} else if (oldCount > 1) {
			heldTouchActions.put(action, oldCount - 1);
		}
	}
	@Override
	protected String[] getArguments() {
		String server = getIntent().getStringExtra(RestartActivity.SERVER);
		if (RestartActivity.validServer(server))
			return new String[] {"-cleanjoin", "+connect", server};
		return super.getArguments();
	}


	public boolean prepareCleanRestart(String server) {
		if (!RestartActivity.validServer(server)) return false;
		final java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
		final java.util.concurrent.atomic.AtomicBoolean started = new java.util.concurrent.atomic.AtomicBoolean();
		runOnUiThread(() -> {
			try {
				nativeShutdownPending = true;
				updateHandler.removeCallbacks(updateRunnable);
				android.content.Intent restart = new android.content.Intent(this, RestartActivity.class);
				restart.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
				restart.putExtra(RestartActivity.SERVER, server);
				restart.putExtra("previousPid", android.os.Process.myPid());
				startActivity(restart);
				started.set(true);
			} catch (RuntimeException exception) {
				nativeShutdownPending = false;
				updateHandler.post(updateRunnable);
				Log.e("SRB2", "Unable to prepare clean restart", exception);
			} finally { ready.countDown(); }
		});
		try { return ready.await(2, java.util.concurrent.TimeUnit.SECONDS) && started.get(); }
		catch (InterruptedException exception) { Thread.currentThread().interrupt(); return false; }
	}

	private InputManager inputManager;
	private boolean controllerTouchpadPressed;
	private long lastTouchpadConsoleTime;

	@Override
	public boolean dispatchTouchEvent(MotionEvent event) {
		if (nativeShutdownPending) return true;
		if (onControllerPointer(event)) return true;
		return super.dispatchTouchEvent(event);
	}

	public boolean onControllerPointer(MotionEvent event) {
		InputDevice device = event.getDevice();
		boolean pointer = event.isFromSource(InputDevice.SOURCE_MOUSE)
				|| event.isFromSource(InputDevice.SOURCE_TOUCHPAD)
				|| event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE);
		if (!pointer || device == null
				|| !(SDLControllerManager.isDeviceSDLJoystick(device.getId())
					|| device.getVendorId() == 0x054c))
			return false;

		int action = event.getActionMasked();
		if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_BUTTON_PRESS) {
			if ((event.getButtonState() & MotionEvent.BUTTON_PRIMARY) != 0)
				controllerTouchpadPressed = true;
		} else if (action == MotionEvent.ACTION_CANCEL) {
			controllerTouchpadPressed = false;
		} else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_BUTTON_RELEASE) {
			boolean clicked = controllerTouchpadPressed;
			controllerTouchpadPressed = false;
			long now = SystemClock.uptimeMillis();
			if (clicked && now - lastTouchpadConsoleTime >= 600) {
				lastTouchpadConsoleTime = now;
				if (masterTouchClass != null) masterTouchClass.onControllerActivity(device.getId());
				SDLActivity.onNativeKeyDown(KeyEvent.KEYCODE_GRAVE);
				SDLActivity.onNativeKeyUp(KeyEvent.KEYCODE_GRAVE);
			}
		}


		return true;
	}
	private final InputManager.InputDeviceListener controllerListener = new InputManager.InputDeviceListener() {
		@Override public void onInputDeviceAdded(int deviceId) {}
		@Override public void onInputDeviceChanged(int deviceId) {
			if (!SDLControllerManager.isDeviceSDLJoystick(deviceId))
				onInputDeviceRemoved(deviceId);
		}
		@Override public void onInputDeviceRemoved(int deviceId) {
			if (masterTouchClass != null) masterTouchClass.onControllerRemoved(deviceId);
		}
	};

	@Override
	public boolean dispatchKeyEvent(KeyEvent event) {
		if (nativeShutdownPending) return true;
		if (touchEditor != null && (event.getKeyCode() == KeyEvent.KEYCODE_BACK
				|| event.getKeyCode() == KeyEvent.KEYCODE_ESCAPE)) {
			if (event.getAction() == KeyEvent.ACTION_UP) touchEditor.cancel();
			return true;
		}
		if (masterTouchClass != null && event.getAction() == KeyEvent.ACTION_DOWN
				&& SDLControllerManager.isDeviceSDLJoystick(event.getDeviceId())
				&& (KeyEvent.isGamepadButton(event.getKeyCode())
					|| event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP
					|| event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN
					|| event.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT
					|| event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT
					|| event.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER
					|| event.getKeyCode() == KeyEvent.KEYCODE_BACK))
			masterTouchClass.onControllerActivity(event.getDeviceId());

		return super.dispatchKeyEvent(event);
	}

	@Override
	public boolean dispatchGenericMotionEvent(MotionEvent event) {
		if (nativeShutdownPending) return true;
		if (onControllerPointer(event)) return true;
		if (masterTouchClass != null && event.getActionMasked() == MotionEvent.ACTION_MOVE
				&& event.isFromSource(InputDevice.SOURCE_JOYSTICK)
				&& SDLControllerManager.isDeviceSDLJoystick(event.getDeviceId())) {
			InputDevice device = event.getDevice();
			for (InputDevice.MotionRange range : device.getMotionRanges()) {


				if ((range.getSource() & InputDevice.SOURCE_CLASS_JOYSTICK) != 0
						&& range.getMin() < 0 && range.getMax() > 0
						&& Math.abs(event.getAxisValue(range.getAxis())) > Math.max(0.2f, range.getFlat())) {
					masterTouchClass.onControllerActivity(event.getDeviceId());
					break;
				}
			}
		}
		return super.dispatchGenericMotionEvent(event);
	}
	private static final int BUNDLED_DATA_VERSION = 55202;
	private static final String[] BUNDLED_DATA_FILES = {
			"srb2.pk3", "zones.pk3", "characters.pk3", "music.pk3"
	};
	private static final long[] BUNDLED_DATA_SIZES = {
			50115266L, 18503511L, 2044315L, 99639560L
	};
	private static final String BUNDLED_MODELS = "official-models-v2215.pk3";
	private static final long BUNDLED_MODELS_SIZE = 4779377L;
	private static final String MASTER_SERVER_CERTIFICATE = "hms-cert.pem";
	private static final long MASTER_SERVER_CERTIFICATE_SIZE = 225619L;

	public static MasterControls masterTouchClass;

	public static Border gameBorder;

	public static int gameWidth = 0;
	public static int gameHeight = 0;
	public static int gameDup = 0;

	private int lastLayoutWidth = 0;
	private int lastLayoutHeight = 0;
	private int displayRefreshRate;
	private int refreshHintDisplay = Display.INVALID_DISPLAY;
	private int refreshHintMode;
	private int refreshHintCap;

	private final Handler updateHandler = new Handler();

	public static native int nativeGetGameWidth();
	public static native int nativeGetGameHeight();
	public static native int nativeGetGameDup();
	private static native void nativeSetDisplayRefreshRate(int refreshRate);
	private static native int nativeGetFrameRateLimit();

	public static native boolean nativeOnTouchDown(int id, float x, float y);
	public static native boolean nativeOnTouchUp(int id, float x, float y);

	private static LruCache<String, Bitmap> borderCache;

	static {

		final int maxMemory = (int) (Runtime.getRuntime().maxMemory() / 1024);
		final int cacheSize = maxMemory / 8;

		borderCache = new LruCache<String, Bitmap>(cacheSize) {
			@Override
			protected int sizeOf(String key, Bitmap bitmap) {
				return bitmap.getByteCount() / 1024;
			}
		};
	}

	public static void preloadBorderImage(final String name, final byte[] data) {
		mSingleton.runOnUiThread(new Runnable() {
			@Override
			public void run() {
				if (gameBorder == null) return;


				Bitmap bitmap = borderCache.get(name);

				if (bitmap == null && data != null) {

					bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
					if (bitmap != null) {
						borderCache.put(name, bitmap);
					}
				}
			}
		});
	}

	public static void updateBorderImage(final String name, final byte[] data) {
		mSingleton.runOnUiThread(new Runnable() {
			@Override
			public void run() {
				if (gameBorder == null) return;


				Bitmap bitmap = borderCache.get(name);

				if (bitmap == null && data != null) {

					bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
					if (bitmap != null) {
						borderCache.put(name, bitmap);
					}
				}

				if (bitmap != null) {
					gameBorder.setBorderBitmap(bitmap);
				}
			}
		});
	}

	public static boolean checkPermission(String permission) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
			return true;

		Activity activity = (Activity)getContext();
        return activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

	public static boolean inMultiWindowMode() {
		if (Build.VERSION.SDK_INT >= 24) {
            return SRB2Game.mSingleton.isInMultiWindowMode();
		}
		return false;
	}
	private final Runnable updateRunnable = new Runnable() {
		@Override
		public void run() {
			int newWidth = nativeGetGameWidth();
			int newHeight = nativeGetGameHeight();
			int newDup = nativeGetGameDup();

			Display display = mLayout != null ? mLayout.getDisplay() : null;
			updateRefreshRateHint(display);
			int refreshRate = display != null ? Math.round(display.getRefreshRate()) : 0;
			if (refreshRate != displayRefreshRate) {
				displayRefreshRate = refreshRate;
				nativeSetDisplayRefreshRate(refreshRate);
			}

			int curLayoutW = mLayout != null ? mLayout.getWidth() : 0;
			int curLayoutH = mLayout != null ? mLayout.getHeight() : 0;

			if (newWidth != gameWidth || newHeight != gameHeight || newDup != gameDup
					|| curLayoutW != lastLayoutWidth || curLayoutH != lastLayoutHeight) {
				
				onGameResolutionChanged(newWidth, newHeight, newDup);

				if (curLayoutW > 0 && curLayoutH > 0 && newWidth > 0 && newHeight > 0) {
					gameWidth = newWidth;
					gameHeight = newHeight;
					gameDup = newDup;
					lastLayoutWidth = curLayoutW;
					lastLayoutHeight = curLayoutH;
				}
			}

			updateHandler.postDelayed(this, 200);
		}
	};

	private void updateRefreshRateHint(Display display) {
		if (display == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;

		Display.Mode current = display.getMode();
		int cap = nativeGetFrameRateLimit();
		int displayId = display.getDisplayId();
		if (refreshHintDisplay == displayId && refreshHintMode == current.getModeId()
				&& refreshHintCap == cap) return;
		refreshHintDisplay = displayId;
		refreshHintMode = current.getModeId();
		refreshHintCap = cap;

		// Android decides which rate it can grant under the user's display settings.
		float preferredRate = 0;
		for (Display.Mode mode : display.getSupportedModes()) {
			if (mode.getPhysicalWidth() == current.getPhysicalWidth()
					&& mode.getPhysicalHeight() == current.getPhysicalHeight()
					&& (cap <= 0 || Math.round(mode.getRefreshRate()) <= cap)) {
				preferredRate = Math.max(preferredRate, mode.getRefreshRate());
			}
		}
		WindowManager.LayoutParams params = getWindow().getAttributes();
		if (params.preferredRefreshRate != preferredRate) {
			params.preferredRefreshRate = preferredRate;
			getWindow().setAttributes(params);
		}
	}

	protected void onGameResolutionChanged(int width, int height, int dup) {
		Log.d("SRB2", "Resolution changed: " + width + "x" + height + " (dup: " + dup + ")");

		int screenW = mLayout.getWidth();
		int screenH = mLayout.getHeight();

		if (screenW == 0 || screenH == 0 || width == 0 || height == 0)
			return;



		Rect hole = new Rect(0, 0, screenW, screenH);

		if (gameBorder != null) {
			gameBorder.setHole(hole);
		}
	}

	static void resetBorder() {
		gameBorder.resetBitmap();
	}

	private boolean hasBundledGameData() throws IOException {
		String[] assets = getAssets().list("");
		if (assets == null)
			return false;
		for (String asset : assets) {
			if (BUNDLED_DATA_FILES[0].equals(asset))
				return true;
		}
		return false;
	}

	private void installPrivateAsset(String asset, String filename, long size) throws IOException {
		File destination = new File(getFilesDir(), filename);
		if (destination.isFile() && destination.length() == size)
			return;

		File temporary = File.createTempFile(filename, ".tmp", getFilesDir());
		try {
			long copied = 0;
			byte[] buffer = new byte[64 * 1024];
			try (InputStream input = getAssets().open(asset);
				 FileOutputStream output = new FileOutputStream(temporary)) {
				int count;
				while ((count = input.read(buffer)) != -1) {
					output.write(buffer, 0, count);
					copied += count;
				}
			}
			if (copied != size)
				throw new IOException(filename + " has an unexpected size.");
			if (!temporary.renameTo(destination))
				throw new IOException("Could not install " + destination.getName());
		} finally {
			temporary.delete();
		}
	}

	private boolean installBundledGameData() {
		try {
			if (!hasBundledGameData())
				return true;

			File[] mediaDirs = getExternalMediaDirs();
			File dataDir = (mediaDirs != null && mediaDirs.length > 0 && mediaDirs[0] != null)
					? new File(mediaDirs[0], "SRB2 v2.2") : null;
			if (dataDir == null)
				throw new IOException("Android did not provide a public media directory.");
			if (!dataDir.exists() && !dataDir.mkdirs())
				throw new IOException("Could not create " + dataDir.getAbsolutePath());

			SharedPreferences preferences = getSharedPreferences("bundled-data", MODE_PRIVATE);
			boolean current = preferences.getInt("version", 0) == BUNDLED_DATA_VERSION;
			for (int i = 0; i < BUNDLED_DATA_FILES.length; i++) {
				File destination = new File(dataDir, BUNDLED_DATA_FILES[i]);
				if (current && destination.isFile() && destination.length() == BUNDLED_DATA_SIZES[i])
					continue;

				File temporary = new File(dataDir, BUNDLED_DATA_FILES[i] + ".tmp");
				if (temporary.exists() && !temporary.delete())
					throw new IOException("Could not replace " + temporary.getName());

				long copied = 0;
				byte[] buffer = new byte[256 * 1024];
				try (InputStream input = getAssets().open(BUNDLED_DATA_FILES[i]);
					 FileOutputStream output = new FileOutputStream(temporary)) {
					int count;
					while ((count = input.read(buffer)) != -1) {
						output.write(buffer, 0, count);
						copied += count;
					}
					output.flush();
				}

				if (copied != BUNDLED_DATA_SIZES[i]) {
					temporary.delete();
					throw new IOException(BUNDLED_DATA_FILES[i] + " has an unexpected size.");
				}
				if (destination.exists() && !destination.delete())
					throw new IOException("Could not update " + destination.getName());
				if (!temporary.renameTo(destination))
					throw new IOException("Could not install " + destination.getName());
			}



			installPrivateAsset("hms/cert", MASTER_SERVER_CERTIFICATE, MASTER_SERVER_CERTIFICATE_SIZE);
			try {
				installPrivateAsset(BUNDLED_MODELS, BUNDLED_MODELS, BUNDLED_MODELS_SIZE);
			} catch (IOException error) {
				Log.w("SRB2", "Could not install the optional bundled 3D models", error);
			}

			if (!preferences.edit().putInt("version", BUNDLED_DATA_VERSION).commit())
				throw new IOException("Could not record the installed data version.");
			return true;
		} catch (IOException error) {
			Log.e("SRB2", "Could not install bundled game data", error);
			return false;
		}
	}
	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		if (!installBundledGameData()) {
			mBrokenLibraries = true;
			new AlertDialog.Builder(this)
					.setTitle("SRB2 data error")
					.setMessage("The bundled SRB2 2.2.15 game data could not be installed. Please reinstall the app.")
					.setPositiveButton("Exit", new DialogInterface.OnClickListener() {
						@Override
						public void onClick(DialogInterface dialog, int which) {
							finish();
						}
					})
					.setCancelable(false)
					.show();
			return;
		}




		gameBorder = new Border(this, null, new Rect(0, 0, 0, 0));
		masterTouchClass = new MasterControls(this, "FakeNothing");

		mLayout.addView(gameBorder);
		mLayout.addView(masterTouchClass);
		inputManager = (InputManager)getSystemService(INPUT_SERVICE);
		if (inputManager != null)
			inputManager.registerInputDeviceListener(controllerListener, updateHandler);

		updateHandler.post(updateRunnable);
	}

	@Override
	protected void onPause() {
		if (masterTouchClass != null) masterTouchClass.suspendTouches();
		super.onPause();
	}

	@Override
	protected void onDestroy() {
		if (inputManager != null) inputManager.unregisterInputDeviceListener(controllerListener);
		super.onDestroy();
		updateHandler.removeCallbacks(updateRunnable);
	}

	@Override
	protected void onResume() {
		super.onResume();
		SDLActivity.setWindowStyle(true);
		if (masterTouchClass != null && touchEditor == null)
			masterTouchClass.setControlsVisible(true);
	}
}
