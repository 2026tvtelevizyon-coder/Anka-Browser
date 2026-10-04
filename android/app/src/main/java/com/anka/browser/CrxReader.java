/*
 * ANKA Browser — CRX okuyucu (Java)
 *
 * Chrome Web Mağazası uzantıları CRX2/CRX3 kapsayıcı biçiminde gelir. Bu sınıf
 * kapsayıcıyı çözer, gömülü ZIP arşivini çıkarır, CRX3 dijital imzasını
 * (SHA-256 + RSA) doğrular ve uzantı kimliğini Chrome ile aynı kuralla üretir.
 *
 * CRX3 yapısı:  "Cr24" | sürüm(4) | başlık boyutu(4) | protobuf başlık | zip
 * CRX2 yapısı:  "Cr24" | sürüm(2) | anahtar boyutu(4) | imza boyutu(4) | anahtar | imza | zip
 *
 * İmza doğrulaması (CRX3):
 *   mesaj = "CRX3 SignedData\0" + LE32(len(signed_header_data)) + signed_header_data + zip
 *   imza  = AsymmetricKeyProof.signature (SHA256withRSA, gömülü açık anahtarla doğrulanır)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser;

import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class CrxReader {

    private static final String TAG = "AnkaCrx";
    private static final byte[] MAGIC = {'C', 'r', '2', '4'};
    private static final byte[] SIGNED_DATA_MAGIC = "CRX3 SignedData\0".getBytes();

    private CrxReader() { }

    /** CRX çözümleme sonucu. */
    public static final class Result {
        public final int version;
        public final byte[] zipData;
        public final String extensionId;      // crx_id (a-p harfleri) veya null
        public final boolean signatureValid;  // CRX3 imzası doğrulandı mı?
        public final String signKeySha256;    // imzalayan açık anahtarın özeti
        public final String detail;

        Result(int version, byte[] zipData, String extensionId, boolean signatureValid,
               String signKeySha256, String detail) {
            this.version = version;
            this.zipData = zipData;
            this.extensionId = extensionId;
            this.signatureValid = signatureValid;
            this.signKeySha256 = signKeySha256;
            this.detail = detail;
        }
    }

    /** CRX dosyasını çözer ve doğrular. */
    public static Result parse(byte[] data) throws IOException {
        if (data.length < 16) throw new IOException("CRX dosyası çok küçük");
        for (int i = 0; i < 4; i++) {
            if (data[i] != MAGIC[i]) throw new IOException("CRX imzası bulunamadı (Cr24)");
        }
        int version = readIntLE(data, 4);
        if (version == 3) {
            int headerSize = readIntLE(data, 8);
            if (headerSize <= 0 || 12L + headerSize > data.length) {
                throw new IOException("CRX3 başlık boyutu geçersiz");
            }
            byte[] header = new byte[headerSize];
            System.arraycopy(data, 12, header, 0, headerSize);
            int zipStart = 12 + headerSize;
            byte[] zip = new byte[data.length - zipStart];
            System.arraycopy(data, zipStart, zip, 0, zip.length);

            Proto headerProto = Proto.parse(header);
            byte[] signedHeaderData = headerProto.firstBytes(10000);
            String crxId = null;
            if (signedHeaderData != null) {
                Proto signed = Proto.parse(signedHeaderData);
                byte[] idBytes = signed.firstBytes(1);
                if (idBytes != null) crxId = bytesToExtensionId(idBytes);
            }

            boolean verified = false;
            String keyHash = null;
            String detail;
            List<byte[]> proofs = headerProto.allBytes(2);   // AsymmetricKeyProof kayıtları
            if (proofs.isEmpty()) {
                detail = "CRX3 başlığında imza kaydı yok (imza doğrulanamadı)";
            } else if (signedHeaderData == null) {
                detail = "signed_header_data bulunamadı";
            } else {
                detail = "imza doğrulanamadı";
                for (byte[] proofBlob : proofs) {
                    Proto proof = Proto.parse(proofBlob);
                    byte[] publicKey = proof.firstBytes(1);
                    byte[] signature = proof.firstBytes(2);
                    if (publicKey == null || signature == null) continue;
                    keyHash = sha256Hex(publicKey);
                    byte[] message = buildSignedMessage(signedHeaderData, zip);
                    if (verifyRsa(publicKey, signature, message)) {
                        verified = true;
                        detail = "CRX3 imzası doğrulandı";
                        break;
                    }
                }
            }
            return new Result(3, zip, crxId, verified, keyHash, detail);
        }
        if (version == 2) {
            int pubKeyLen = readIntLE(data, 8);
            int sigLen = readIntLE(data, 12);
            int zipStart = 16 + pubKeyLen + sigLen;
            if (pubKeyLen <= 0 || sigLen <= 0 || zipStart >= data.length) {
                throw new IOException("CRX2 başlığı geçersiz");
            }
            byte[] publicKey = new byte[pubKeyLen];
            System.arraycopy(data, 16, publicKey, 0, pubKeyLen);
            byte[] signature = new byte[sigLen];
            System.arraycopy(data, 16 + pubKeyLen, signature, 0, sigLen);
            byte[] zip = new byte[data.length - zipStart];
            System.arraycopy(data, zipStart, zip, 0, zip.length);

            boolean verified = verifyRsa(publicKey, signature, zip);
            String id = extensionIdFromPublicKey(publicKey);
            return new Result(2, zip, id, verified, sha256Hex(publicKey),
                    verified ? "CRX2 imzası doğrulandı" : "CRX2 imzası doğrulanamadı");
        }
        throw new IOException("desteklenmeyen CRX sürümü: " + version);
    }

    /** İmzalanan mesajı oluşturur (Chrome ile aynı biçim). */
    private static byte[] buildSignedMessage(byte[] signedHeaderData, byte[] zip) {
        ByteBuffer size = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
        size.putInt(signedHeaderData.length);
        ByteArrayOutputStream out = new ByteArrayOutputStream(
                SIGNED_DATA_MAGIC.length + 4 + signedHeaderData.length + zip.length);
        try {
            out.write(SIGNED_DATA_MAGIC);
            out.write(size.array());
            out.write(signedHeaderData);
            out.write(zip);
        } catch (IOException e) {
            Log.w(TAG, "mesaj oluşturulamadı: " + e.getMessage());
        }
        return out.toByteArray();
    }

    private static boolean verifyRsa(byte[] derPublicKey, byte[] signature, byte[] message) {
        try {
            PublicKey key = KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(derPublicKey));
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            verifier.update(message);
            return verifier.verify(signature);
        } catch (Exception e) {
            Log.w(TAG, "imza doğrulama hatası: " + e.getMessage());
            return false;
        }
    }

    /** Chrome kuralı: anahtarın SHA-256 özetinin ilk 16 baytı → a-p harfleri. */
    public static String extensionIdFromPublicKey(byte[] publicKey) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return bytesToExtensionId(md.digest(publicKey));
        } catch (Exception e) {
            return null;
        }
    }

    /** Hash → "a-p" harfli 32 karakterlik uzantı kimliği. */
    public static String bytesToExtensionId(byte[] hash) {
        StringBuilder sb = new StringBuilder(32);
        for (int i = 0; i < 16 && i < hash.length; i++) {
            int value = hash[i] & 0xFF;
            sb.append((char) ('a' + (value >> 4)));
            sb.append((char) ('a' + (value & 0x0F)));
        }
        return sb.toString();
    }

    /** CRX dosyasını indirmeden doğrudan akıştan okur. */
    public static Result parseStream(InputStream in) throws IOException {
        return parse(readAll(in));
    }

    /** ZIP içeriğini dizine çıkarır (zip-slip koruması ile). */
    public static int extractZip(byte[] zipData, File targetDir) throws IOException {
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw new IOException("hedef dizin oluşturulamadı: " + targetDir);
        }
        int count = 0;
        byte[] buffer = new byte[16384];
        ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zipData));
        try {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.contains("..") || name.startsWith("/") || name.contains("\\..")) {
                    throw new IOException("güvensiz arşiv yolu: " + name);
                }
                File out = new File(targetDir, name);
                if (entry.isDirectory()) {
                    if (!out.exists() && !out.mkdirs()) {
                        throw new IOException("dizin oluşturulamadı: " + out);
                    }
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IOException("dizin oluşturulamadı: " + parent);
                }
                FileOutputStream fos = new FileOutputStream(out);
                try {
                    int read;
                    while ((read = zin.read(buffer)) > 0) {
                        fos.write(buffer, 0, read);
                    }
                } finally {
                    fos.close();
                }
                count++;
            }
        } finally {
            zin.close();
        }
        return count;
    }

    /** ZIP dosyasını dizine çıkarır. */
    public static int extractZipFile(File zipFile, File targetDir) throws IOException {
        FileInputStream fis = new FileInputStream(zipFile);
        try {
            return extractZip(readAll(fis), targetDir);
        } finally {
            fis.close();
        }
    }

    // --------------------------------------------------------------- yardımcılar

    public static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return toHex(md.digest(data));
        } catch (Exception e) {
            return "";
        }
    }

    public static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static int readIntLE(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
    }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, in.available()));
        byte[] buffer = new byte[16384];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    public static void writeFile(File file, byte[] data) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("dizin oluşturulamadı: " + parent);
        }
        OutputStream out = new FileOutputStream(file);
        try {
            out.write(data);
        } finally {
            out.close();
        }
    }

    /**
     * Minimal protobuf ayrıştırıcı: alanları (numara → ham baytlar) toplar.
     * Uzantı manifestoları için JSON kullanılır; protobuf yalnızca CRX3
     * başlığını okumak için gereklidir.
     */
    static final class Proto {
        private final List<int[]> fields = new ArrayList<>();      // {numara, ofset, uzunluk}
        private final byte[] data;

        private Proto(byte[] data) {
            this.data = data;
        }

        static Proto parse(byte[] data) {
            Proto proto = new Proto(data);
            int index = 0;
            while (index < data.length) {
                long[] tag = readVarint(data, index);
                if (tag == null) break;
                int wireType = (int) (tag[0] & 0x7);
                int fieldNumber = (int) (tag[0] >>> 3);
                index = (int) tag[1];
                if (wireType == 2) {
                    long[] len = readVarint(data, index);
                    if (len == null) break;
                    int length = (int) len[0];
                    int start = (int) len[1];
                    int end = start + length;
                    if (end > data.length) break;
                    proto.fields.add(new int[]{fieldNumber, start, length});
                    index = end;
                } else if (wireType == 0) {
                    long[] value = readVarint(data, index);
                    if (value == null) break;
                    index = (int) value[1];
                } else if (wireType == 5) {
                    index += 4;
                } else if (wireType == 1) {
                    index += 8;
                } else {
                    break;
                }
            }
            return proto;
        }

        byte[] firstBytes(int fieldNumber) {
            for (int[] f : fields) {
                if (f[0] == fieldNumber) {
                    byte[] out = new byte[f[2]];
                    System.arraycopy(data, f[1], out, 0, f[2]);
                    return out;
                }
            }
            return null;
        }

        List<byte[]> allBytes(int fieldNumber) {
            List<byte[]> out = new ArrayList<>();
            for (int[] f : fields) {
                if (f[0] == fieldNumber) {
                    byte[] slice = new byte[f[2]];
                    System.arraycopy(data, f[1], slice, 0, f[2]);
                    out.add(slice);
                }
            }
            return out;
        }

        private static long[] readVarint(byte[] buffer, int index) {
            long result = 0;
            int shift = 0;
            int position = index;
            while (position < buffer.length) {
                int b = buffer[position++] & 0xFF;
                result |= (long) (b & 0x7F) << shift;
                if ((b & 0x80) == 0) return new long[]{result, position};
                shift += 7;
                if (shift > 63) return null;
            }
            return null;
        }
    }
}
