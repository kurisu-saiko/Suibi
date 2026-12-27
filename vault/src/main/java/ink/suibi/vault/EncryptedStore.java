package ink.suibi.vault;

import static ink.suibi.vault.Crypto.*;

import ink.suibi.domain.Pictures;
import ink.suibi.domain.Record;
import ink.suibi.domain.Store;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.util.*;

/**
 * One append-only encrypted journal. A header authenticates the key even for an empty book. Each
 * independent GCM record is bound to the file, its offset and previous tag. Never truncate or
 * recreate a file on an unlock or decoding error.
 */
public final class EncryptedStore implements Store, Pictures {
  private static final byte BINARY = RecordCodec.PICTURE;
  private static final int META = 33;

  // Only the authenticated location is retained after replay, never the full photo.
  private static final class Location {
    final UUID scope;
    final long position;
    final int length;
    final byte[] context;

    Location(UUID scope, long position, int length, byte[] context) {
      this.scope = scope;
      this.position = position;
      this.length = length;
      this.context = context;
    }
  }

  private final Map<UUID, Location> images = new HashMap<>();

  private void indexPicture(byte[] data, long start, byte[] aad) throws IOException {
    if (data.length <= META) throw new IOException("Missing image");
    ByteBuffer input = ByteBuffer.wrap(data);
    input.get();
    UUID scope = new UUID(input.getLong(), input.getLong()),
        id = new UUID(input.getLong(), input.getLong());
    if (images.containsKey(id)) throw new IOException("Duplicate image ID");
    images.put(id, new Location(scope, start + 4, data.length + OVERHEAD, aad));
  }

  @Override
  public boolean belongs(UUID scope, UUID id) {
    Location p = images.get(id);
    return p != null && scope.equals(p.scope);
  }

  @Override
  public byte[] picture(UUID scope, UUID id) throws IOException {
    if (!belongs(scope, id)) throw new IOException("Unavailable image");
    Location location = images.get(id);
    try (Storage.Access io = storage.open(false)) {
      byte[] plain = open(key, location.context, read(io, location.position, location.length));
      try {
        return Arrays.copyOfRange(plain, META, plain.length);
      } finally {
        Arrays.fill(plain, (byte) 0);
      }
    } catch (GeneralSecurityException e) {
      throw new IOException("Image verification failed", e);
    }
  }

  @Override
  public UUID putPicture(UUID scope, byte[] bytes) throws IOException {
    if (bytes.length == 0 || bytes.length > RecordCodec.LIMIT - META)
      throw new IOException("Image too large");
    UUID id = UUID.randomUUID();
    byte[] payload =
        ByteBuffer.allocate(META + bytes.length)
            .put(BINARY)
            .putLong(scope.getMostSignificantBits())
            .putLong(scope.getLeastSignificantBits())
            .putLong(id.getMostSignificantBits())
            .putLong(id.getLeastSignificantBits())
            .put(bytes)
            .array();
    long start = end;
    byte[] aad = context(payload.length + OVERHEAD);
    appendBytes(payload);
    images.put(id, new Location(scope, start + 4, payload.length + OVERHEAD, aad));
    return id;
  }

  private static final byte[] FORMAT = {'S', 'U', 'I', 'B', 'I', 1, 0, 0};
  private static final int PREFIX = 8 + 12 + 16;
  private static final int HEADER = PREFIX + OVERHEAD;
  private final Storage storage;
  private byte[] key, header, lastTag;
  private long end;
  private volatile boolean readOnly;
  private boolean loaded;
  private long scannedSize, verified;

  public enum Problem {
    NONE,
    INCOMPLETE,
    LENGTH,
    AUTHENTICATION,
    UNSUPPORTED,
    INVALID
  }

  private Problem problem = Problem.NONE;

  public Problem problem() {
    return problem;
  }

  public long verifiedRecords() {
    return verified;
  }

  private void stop(Problem reason) {
    problem = reason;
    readOnly = true;
  }

  public static final class Locked extends IOException {}

  public static final class Unsupported extends IOException {}

  public static final class Conflict extends IOException {}

  private EncryptedStore(Storage storage) {
    this.storage = storage;
  }

  /** Only call with a file newly created by the caller. The passphrase is consumed. */
  public static EncryptedStore create(Storage storage, char[] phrase) throws IOException {
    return initialize(storage, phrase, true);
  }

  public static EncryptedStore unlock(Storage storage, char[] phrase) throws IOException {
    return initialize(storage, phrase, false);
  }

  private static EncryptedStore initialize(Storage storage, char[] phrase, boolean create)
      throws IOException {
    EncryptedStore store = new EncryptedStore(storage);
    boolean ok = false;
    try {
      if (phrase.length == 0) throw new Locked();
      try (Storage.Access io = storage.open(create)) {
        if (create) {
          if (io.size() != 0) throw new Conflict();
          byte[] salt = random(16);
          byte[] prefix =
              ByteBuffer.allocate(PREFIX)
                  .put(FORMAT)
                  .putInt(MEMORY_KIB)
                  .putInt(PASSES)
                  .putInt(LANES)
                  .put(salt)
                  .array();
          store.key = derive(phrase, salt);
          byte[] check = seal(store.key, prefix, new byte[0]);
          store.header = ByteBuffer.allocate(HEADER).put(prefix).put(check).array();
          if (io.size() != 0) throw new Conflict();
          writeAndVerify(io, 0, store.header);
        } else {
          if (io.size() < HEADER) throw new Unsupported();
          store.header = read(io, 0, HEADER);
          ByteBuffer raw = ByteBuffer.wrap(store.header);
          byte[] magic = new byte[8];
          raw.get(magic);
          // A corrupt header must never control the KDF memory or CPU cost.
          if (!Arrays.equals(magic, FORMAT)
              || raw.getInt() != MEMORY_KIB
              || raw.getInt() != PASSES
              || raw.getInt() != LANES) throw new Unsupported();
          byte[] salt = new byte[16];
          raw.get(salt);
          store.key = derive(phrase, salt);
          try {
            open(
                store.key,
                Arrays.copyOf(store.header, PREFIX),
                Arrays.copyOfRange(store.header, PREFIX, HEADER));
          } catch (GeneralSecurityException e) {
            throw new Locked();
          }
        }
        store.advance(HEADER, store.header);
      }
      ok = true;
      return store;
    } catch (GeneralSecurityException e) {
      throw new IOException("Encryption unavailable", e);
    } finally {
      Arrays.fill(phrase, '\0');
      if (!ok) store.close();
    }
  }

  private static byte[] read(Storage.Access io, long offset, int size) throws IOException {
    byte[] b = new byte[size];
    io.read(offset, b);
    return b;
  }

  private static void writeAndVerify(Storage.Access io, long offset, byte[] frame)
      throws IOException {
    io.write(offset, frame);
    io.sync();
    if (io.size() != offset + frame.length || !Arrays.equals(frame, read(io, offset, frame.length)))
      throw new IOException("Write verification failed");
  }

  private void advance(long next, byte[] frame) {
    end = next;
    lastTag = Arrays.copyOfRange(frame, frame.length - 16, frame.length);
  }

  private byte[] context(int length) {
    return ByteBuffer.allocate(HEADER + 28)
        .put(header)
        .putLong(end)
        .put(lastTag)
        .putInt(length)
        .array();
  }

  @Override
  public void replay(Receiver receiver) throws IOException {
    scan(receiver, null, -1);
  }

  private void replayFrame(Receiver receiver, LegacyRecords compatibility, byte[] plain, int n)
      throws IOException {
    if (plain.length == 0) throw new IOException("Empty record");
    int type = plain[0] & 255;
    if (type != LegacyRecords.FILES && type != LegacyRecords.CHUNK) compatibility.discard();
    if (type == BINARY) {
      indexPicture(plain, end, context(n));
    } else if (type >= LegacyRecords.FILES && type <= LegacyRecords.CHUNK) {
      compatibility.accept(plain, receiver);
    } else {
      if (type < 1 || type > IndexMarkCodec.TYPE) throw new LegacyRecords.UnknownVersion();
      Record record = RecordCodec.decode(plain);
      receiver.receive(record);
      if (record.kind == Record.Kind.SECTION) compatibility.section(record.space);
    }
  }

  private void scan(Receiver receiver, EncryptedStore target, long stopAt) throws IOException {
    if (loaded || key == null) throw new IllegalStateException();
    LegacyRecords compatibility = new LegacyRecords();
    try (Storage.Access io = storage.open(false)) {
      scannedSize = io.size();
      long limit = stopAt < 0 ? scannedSize : stopAt;
      if (limit > scannedSize) throw new Conflict();
      if (limit < HEADER || !Arrays.equals(header, read(io, 0, HEADER))) throw new Conflict();
      while (end < limit) {
        if (limit - end < 4) {
          stop(Problem.INCOMPLETE);
          break;
        }
        int n = ByteBuffer.wrap(read(io, end, 4)).getInt();
        if (n < OVERHEAD || n > RecordCodec.LIMIT + OVERHEAD || n > limit - end - 4) {
          stop(
              n < OVERHEAD || n > RecordCodec.LIMIT + OVERHEAD
                  ? Problem.LENGTH
                  : Problem.INCOMPLETE);
          break;
        }
        byte[] blob = read(io, end + 4, n);
        byte[] plain;
        try {
          plain = open(key, context(n), blob);
        } catch (GeneralSecurityException e) {
          stop(Problem.AUTHENTICATION);
          break;
        }
        try {
          if (target != null) target.appendBytes(plain);
          else
            try {
              replayFrame(receiver, compatibility, plain, n);
            } catch (LegacyRecords.UnknownVersion unsupported) {
              stop(Problem.UNSUPPORTED);
              break;
            } catch (IOException invalid) {
              stop(Problem.INVALID);
              break;
            }
        } finally {
          Arrays.fill(plain, (byte) 0);
        }
        advance(end + 4 + n, blob);
        verified++;
      }
      loaded = true;
    }
  }

  @Override
  public void append(Record change) throws IOException {
    appendBytes(RecordCodec.encode(change));
  }

  private void appendBytes(byte[] data) throws IOException {
    if (!loaded || key == null || readOnly) throw new Conflict();
    byte[] blob;
    try {
      blob = seal(key, context(data.length + OVERHEAD), data);
    } catch (GeneralSecurityException e) {
      throw new IOException("Encryption failed", e);
    } finally {
      Arrays.fill(data, (byte) 0);
    }
    byte[] frame = ByteBuffer.allocate(4 + blob.length).putInt(blob.length).put(blob).array();
    try (Storage.Access io = storage.open(true)) {
      if (io.size() != end
          || !Arrays.equals(header, read(io, 0, HEADER))
          || !Arrays.equals(lastTag, read(io, end - 16, 16))) throw new Conflict();
      writeAndVerify(io, end, frame);
    }
    advance(end + frame.length, frame);
  }

  Storage source() {
    return storage;
  }

  void copyInto(EncryptedStore target) throws IOException {
    copyInto(target, -1);
  }

  private void copyInto(EncryptedStore target, long stopAt) throws IOException {
    target.replay(
        r -> {
          throw new Conflict();
        });
    scan(null, target, stopAt);
    if (readOnly || end != target.end) throw new Conflict();
  }

  /** Only the exact prefix already authenticated AND accepted by the document model. */
  void copyVerified(EncryptedStore fresh, EncryptedStore target) throws IOException {
    if (!loaded
        || !readOnly
        || key == null
        || verified == 0
        || problem == Problem.NONE
        || !Arrays.equals(header, fresh.header)) throw new Conflict();
    fresh.copyInto(target, end);
    if (fresh.end != end
        || fresh.scannedSize != scannedSize
        || fresh.verified != verified
        || !Arrays.equals(lastTag, fresh.lastTag)) throw new Conflict();
  }

  void checkSnapshot(Storage file) throws IOException {
    if (!loaded || readOnly || key == null) throw new Conflict();
    try (Storage.Access io = file.open(false)) {
      if (io.size() != end
          || !Arrays.equals(header, read(io, 0, HEADER))
          || !Arrays.equals(lastTag, read(io, end - 16, 16))) throw new Conflict();
    }
  }

  /** Emergency draft exists in process memory only, encrypted and bound to this vault. */
  public byte[] protectDraft(Record r) throws IOException {
    byte[] payload = RecordCodec.encode(r);
    try {
      return seal(key, header, payload);
    } catch (GeneralSecurityException e) {
      throw new IOException(e);
    } finally {
      Arrays.fill(payload, (byte) 0);
    }
  }

  public Record recoverDraft(byte[] sealed) throws IOException {
    byte[] plain;
    try {
      plain = open(key, header, sealed);
    } catch (GeneralSecurityException e) {
      throw new IOException(e);
    }
    try {
      return RecordCodec.decode(plain);
    } finally {
      Arrays.fill(plain, (byte) 0);
    }
  }

  @Override
  public boolean readOnly() {
    return readOnly;
  }

  @Override
  public void close() {
    if (key != null) Arrays.fill(key, (byte) 0);
    key = null;
    images.clear();
    readOnly = true;
  }
}
