package com.otrong.carcontrol.phone;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.util.AtomicFile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;

/** Validates and caches signed brand icons separately from the rule payload. */
final class BrandIcons {
    static final int MAX_BYTES = 128 * 1024;
    static final int MAX_DIMENSION = 512;
    private static final byte[] PNG_SIGNATURE = {
            (byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a
    };

    record ImageInfo(String mimeType, int width, int height) {}

    private BrandIcons() {}

    static ImageInfo inspect(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0) throw new IOException("图标文件为空");
        if (bytes.length > MAX_BYTES) throw new IOException("图标超过大小限制");
        ImageInfo info = header(bytes);
        if (info.width() < 1 || info.height() < 1 || info.width() > MAX_DIMENSION || info.height() > MAX_DIMENSION) {
            throw new IOException("图标尺寸超出限制");
        }
        var options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (options.outWidth > 0 || options.outHeight > 0) {
            if (options.outWidth != info.width() || options.outHeight != info.height()) {
                throw new IOException("图标尺寸信息无效");
            }
            if (!info.mimeType().equals(options.outMimeType)) throw new IOException("图标真实格式无效");
        }
        return info;
    }

    static ImageInfo header(byte[] bytes) throws IOException {
        if (bytes == null) throw new IOException("图标文件为空");
        ImageInfo result;
        if (startsWith(bytes, PNG_SIGNATURE)) result = png(bytes);
        else if (bytes.length >= 12 && ascii(bytes, 0, 4).equals("RIFF") && ascii(bytes, 8, 4).equals("WEBP")) {
            result = webp(bytes);
        } else {
            throw new IOException("只支持 PNG 或 WebP 图标");
        }
        if (result.width() < 1 || result.height() < 1
                || result.width() > MAX_DIMENSION || result.height() > MAX_DIMENSION) {
            throw new IOException("图标尺寸超出限制");
        }
        return result;
    }

    private static ImageInfo png(byte[] bytes) throws IOException {
        if (bytes.length < 33 || ascii(bytes, 12, 4).equals("IHDR") == false) throw new IOException("PNG 图标损坏");
        int offset = 8;
        int width = 0;
        int height = 0;
        while (offset + 12 <= bytes.length) {
            long length = readUint32BigEndian(bytes, offset);
            if (length > bytes.length - offset - 12) throw new IOException("PNG 图标损坏");
            String type = ascii(bytes, offset + 4, 4);
            if (type.equals("acTL") || type.equals("fcTL") || type.equals("fdAT")) {
                throw new IOException("不支持动画图标");
            }
            if (type.equals("IHDR")) {
                if (length != 13) throw new IOException("PNG 图标损坏");
                width = readInt32BigEndian(bytes, offset + 8);
                height = readInt32BigEndian(bytes, offset + 12);
            }
            offset += 12 + (int) length;
        }
        if (width < 1 || height < 1) throw new IOException("PNG 图标损坏");
        return new ImageInfo("image/png", width, height);
    }

    private static ImageInfo webp(byte[] bytes) throws IOException {
        if (bytes.length < 20) throw new IOException("WebP 图标损坏");
        int offset = 12;
        int width = 0;
        int height = 0;
        boolean extended = false;
        while (offset + 8 <= bytes.length) {
            String type = ascii(bytes, offset, 4);
            long length = readUint32LittleEndian(bytes, offset + 4);
            int payload = offset + 8;
            if (length > bytes.length - payload) throw new IOException("WebP 图标损坏");
            if (type.equals("ANIM") || type.equals("ANMF") || type.equals("ANIMATION")) {
                throw new IOException("不支持动画图标");
            }
            if (type.equals("VP8X")) {
                if (length < 10) throw new IOException("WebP 图标损坏");
                int flags = bytes[payload] & 0xff;
                if ((flags & 0x02) != 0) throw new IOException("不支持动画图标");
                width = 1 + read24LittleEndian(bytes, payload + 4);
                height = 1 + read24LittleEndian(bytes, payload + 7);
                extended = true;
            } else if (type.equals("VP8 ") && width == 0 && length >= 10) {
                if (bytes[payload + 3] != (byte) 0x9d || bytes[payload + 4] != 0x01 || bytes[payload + 5] != 0x2a) {
                    throw new IOException("WebP 图标损坏");
                }
                width = read16LittleEndian(bytes, payload + 6) & 0x3fff;
                height = read16LittleEndian(bytes, payload + 8) & 0x3fff;
            } else if (type.equals("VP8L") && width == 0 && length >= 5) {
                if (bytes[payload] != 0x2f) throw new IOException("WebP 图标损坏");
                int bits = bytes[payload + 1] & 0xff | (bytes[payload + 2] & 0xff) << 8
                        | (bytes[payload + 3] & 0xff) << 16 | (bytes[payload + 4] & 0xff) << 24;
                width = (bits & 0x3fff) + 1;
                height = ((bits >>> 14) & 0x3fff) + 1;
            }
            offset = payload + (int) length + (int) (length & 1);
            if (offset > bytes.length) break;
        }
        if (!extended && width == 0 && height == 0) throw new IOException("WebP 图标损坏");
        if (width < 1 || height < 1) throw new IOException("WebP 图标损坏");
        return new ImageInfo("image/webp", width, height);
    }

    static File cached(Context context, BrandPack pack) {
        if (pack == null || pack.icon() == null) return null;
        String extension = extension(pack.icon().path());
        if (extension.isEmpty()) return null;
        return new File(new File(new File(context.getFilesDir(), "brand-icons"), pack.id()),
                "v" + pack.version() + "/" + pack.icon().sha256() + "." + extension);
    }

    static File verifiedCached(Context context, BrandPack pack) {
        File file = cached(context, pack);
        if (file == null || !file.isFile() || file.length() > MAX_BYTES) return null;
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            if (!sha256(bytes).equals(pack.icon().sha256())) return null;
            ImageInfo info = inspect(bytes);
            return extension(pack.icon().path()).equals(extension(info.mimeType())) ? file : null;
        } catch (IOException invalid) {
            return null;
        }
    }

    static File store(Context context, BrandPack pack, byte[] bytes) throws IOException {
        if (pack == null || pack.icon() == null) throw new IOException("适配包没有图标摘要");
        ImageInfo info = inspect(bytes);
        String expectedExtension = extension(pack.icon().path());
        if (!expectedExtension.equals(extension(info.mimeType()))) throw new IOException("图标真实格式与路径不一致");
        if (!sha256(bytes).equals(pack.icon().sha256())) throw new IOException("图标摘要不匹配");
        File target = cached(context, pack);
        File parent = target.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) throw new IOException("无法创建图标缓存");
        AtomicFile atomic = new AtomicFile(target);
        var output = atomic.startWrite();
        try {
            output.write(bytes);
            atomic.finishWrite(output);
        } catch (IOException failed) {
            atomic.failWrite(output);
            writeFailure(target);
            throw failed;
        }
        return target;
    }

    private static void writeFailure(File target) {
        // AtomicFile keeps the previous verified file; a partially written file is never trusted.
        if (target.isFile() && target.length() > MAX_BYTES) target.delete();
    }

    static void cleanup(Context context, List<BrandPack> installed) {
        File root = new File(context.getFilesDir(), "brand-icons");
        File[] brands = root.listFiles(File::isDirectory);
        if (brands == null) return;
        for (File brand : brands) {
            BrandPack match = installed.stream().filter(pack -> pack.id().equals(brand.getName())).findFirst().orElse(null);
            File[] versions = brand.listFiles(File::isDirectory);
            if (versions == null) continue;
            for (File version : versions) {
                if (match == null || !version.getName().equals("v" + match.version())) {
                    deleteTree(version);
                    continue;
                }
                File[] files = version.listFiles(File::isFile);
                if (files == null) continue;
                String expected = match.icon() == null ? "" : match.icon().sha256();
                for (File file : files) {
                    String name = file.getName();
                    int dot = name.lastIndexOf('.');
                    if (!expected.isEmpty() && name.substring(0, dot < 0 ? name.length() : dot).equals(expected)) continue;
                    file.delete();
                }
            }
            File[] left = brand.listFiles();
            if (left != null && left.length == 0) brand.delete();
        }
        File[] remains = root.listFiles();
        if (remains != null && remains.length == 0) root.delete();
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    static String extension(String pathOrMime) {
        String value = pathOrMime == null ? "" : pathOrMime.toLowerCase(Locale.ROOT);
        if (value.equals("image/png") || value.endsWith(".png")) return "png";
        if (value.equals("image/webp") || value.endsWith(".webp")) return "webp";
        return "";
    }

    static String sha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder text = new StringBuilder(digest.length * 2);
            for (byte value : digest) text.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            return text.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static byte[] readBounded(InputStream input) throws IOException {
        if (input == null) throw new IOException("无法打开图标");
        var output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int count; (count = input.read(buffer)) != -1;) {
            if (output.size() + count > MAX_BYTES) throw new IOException("图标超过大小限制");
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) if (bytes[i] != prefix[i]) return false;
        return true;
    }

    private static String ascii(byte[] bytes, int offset, int length) throws IOException {
        if (offset < 0 || length < 0 || offset + length > bytes.length) throw new IOException("图标数据损坏");
        return new String(bytes, offset, length, StandardCharsets.US_ASCII);
    }

    private static long readUint32BigEndian(byte[] bytes, int at) throws IOException {
        if (at + 4 > bytes.length) throw new IOException("图标数据损坏");
        return ((long) (bytes[at] & 0xff) << 24) | ((bytes[at + 1] & 0xff) << 16)
                | ((bytes[at + 2] & 0xff) << 8) | (bytes[at + 3] & 0xff);
    }

    private static int readInt32BigEndian(byte[] bytes, int at) throws IOException {
        long value = readUint32BigEndian(bytes, at);
        if (value > Integer.MAX_VALUE) throw new IOException("图标尺寸无效");
        return (int) value;
    }

    private static long readUint32LittleEndian(byte[] bytes, int at) throws IOException {
        if (at + 4 > bytes.length) throw new IOException("图标数据损坏");
        return (bytes[at] & 0xffL) | ((bytes[at + 1] & 0xffL) << 8)
                | ((bytes[at + 2] & 0xffL) << 16) | ((bytes[at + 3] & 0xffL) << 24);
    }

    private static int read16LittleEndian(byte[] bytes, int at) throws IOException {
        if (at + 2 > bytes.length) throw new IOException("图标数据损坏");
        return (bytes[at] & 0xff) | ((bytes[at + 1] & 0xff) << 8);
    }

    private static int read24LittleEndian(byte[] bytes, int at) throws IOException {
        if (at + 3 > bytes.length) throw new IOException("图标数据损坏");
        return (bytes[at] & 0xff) | ((bytes[at + 1] & 0xff) << 8) | ((bytes[at + 2] & 0xff) << 16);
    }
}