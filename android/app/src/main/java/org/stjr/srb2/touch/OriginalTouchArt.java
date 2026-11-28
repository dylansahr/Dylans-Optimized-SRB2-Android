package org.stjr.srb2.touch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

final class OriginalTouchArt {
    static final String CONTROLS = "Graphics/Android/Controls/";
    static final String NAVIGATION = "Graphics/Android/Navigation/";
    private static final String FONT = "Graphics/Fonts/STCFN/STCFN";
    private static final int MAX_PATCH_BYTES = 1024 * 1024;

    final Bitmap[] letters = new Bitmap[26];
    Bitmap backing;
    Bitmap cursor;
    Bitmap back;
    Bitmap confirm;
    Bitmap console;

    OriginalTouchArt(Context context) {
        File[] media = context.getExternalMediaDirs();
        File data = media.length > 0 && media[0] != null
                ? new File(media[0], "SRB2 v2.2/srb2.pk3") : null;
        try {
            int[] colors = new int[256];
            if (data != null && data.isFile()) {
                try (ZipFile game = new ZipFile(data);
                     InputStream palette = game.getInputStream(game.getEntry("PLAYPAL"))) {
                    readPalette(palette, colors);
                    for (int letter = 0; letter < letters.length; letter++) {
                        ZipEntry glyph = game.getEntry(FONT + "0" + ('A' + letter));
                        if (glyph != null) {
                            try (InputStream input = game.getInputStream(glyph)) {
                                letters[letter] = readPatch(input, colors);
                            }
                        }
                    }
                }
            } else {
                try (ZipInputStream game = new ZipInputStream(context.getAssets().open("srb2.pk3"))) {
                    ZipEntry entry;
                    do {
                        entry = game.getNextEntry();
                    } while (entry != null && !entry.getName().equals("PLAYPAL"));
                    if (entry == null) throw new IOException("PLAYPAL is missing");
                    readPalette(game, colors);
                }
            }
            try (ZipInputStream android = new ZipInputStream(context.getAssets().open("android.pk3"))) {
                for (ZipEntry entry; (entry = android.getNextEntry()) != null;) {
                    switch (entry.getName()) {
                        case CONTROLS + "JOY_BACKING.lmp": backing = readPatch(android, colors); break;
                        case CONTROLS + "JOY_CURSOR.lmp": cursor = readPatch(android, colors); break;
                        case NAVIGATION + "NAV_BACK.lmp": back = readPatch(android, colors); break;
                        case NAVIGATION + "NAV_CONFIRM.lmp": confirm = readPatch(android, colors); break;
                        case NAVIGATION + "NAV_CONSOLE_SHORT.lmp": console = readPatch(android, colors); break;
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.w("OriginalTouchArt", "Could not load the original touch artwork", e);
        }
    }

    private static void readPalette(InputStream input, int[] colors) throws IOException {
        for (int i = 0; i < colors.length; i++) {
            int red = input.read();
            int green = input.read();
            int blue = input.read();
            if (blue < 0) throw new IOException("Incomplete PLAYPAL");
            colors[i] = Color.rgb(red, green, blue);
        }
    }

    private static Bitmap readPatch(InputStream input, int[] colors) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = input.read(buffer)) != -1;) {
            if (n > MAX_PATCH_BYTES - bytes.size())
                throw new IOException("Touch patch exceeds the supported size");
            bytes.write(buffer, 0, n);
        }
        ByteBuffer patch = ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        if (patch.remaining() < 8) throw new IOException("Touch patch header is missing");
        int width = patch.getShort(0);
        int height = patch.getShort(2);
        int start = 8 + width * 4;
        if (width <= 0 || height <= 0 || width > 512 || height > 512 || start > patch.limit())
            throw new IOException("Invalid touch patch dimensions");

        int[] pixels = new int[width * height];
        for (int x = 0; x < width; x++) {
            int offset = patch.getInt(8 + x * 4);
            if (offset < start || offset >= patch.limit())
                throw new IOException("Invalid touch patch column");
            patch.position(offset);
            int previousRow = -1;
            while (true) {
                int row = patch.get() & 255;
                if (row == 255) break;
                int count = patch.get() & 255;
                patch.get();
                if (row <= previousRow) row += previousRow;
                if (row > height || count > height - row || patch.remaining() <= count)
                    throw new IOException("Invalid touch patch post");
                for (int y = row; y < row + count; y++) {
                    int index = patch.get() & 255;
                    if (index != 255) pixels[y * width + x] = colors[index];
                }
                patch.get();
                previousRow = row;
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }
}

