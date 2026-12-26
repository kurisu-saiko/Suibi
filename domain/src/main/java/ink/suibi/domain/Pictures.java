package ink.suibi.domain;
import java.io.IOException;
import java.util.UUID;

/** The serial IO worker stores a photo once, then reads it only for the requesting scope. */
public interface Pictures {
    UUID putPicture(UUID scope, byte[] bytes) throws IOException;
    byte[] picture(UUID scope, UUID id) throws IOException;
    boolean belongs(UUID scope, UUID id);
}
