package org.finos.vuu.toolbox;

import org.junit.Test;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

import static org.junit.Assert.assertEquals;

/**
 * Guards the Java 17 compiler level of this module: it both uses Java 17 language constructs
 * (so it fails to compile below 17) and asserts the emitted class file version.
 */
public class JavaLanguageLevelTest {

    private static final int JAVA_17_CLASS_FILE_MAJOR_VERSION = 61;

    sealed interface Level permits Supported, Unsupported {
    }

    record Supported(int version) implements Level {
    }

    record Unsupported(int version) implements Level {
    }

    @Test
    public void compilesAndRunsJava17LanguageFeatures() {
        Level level = new Supported(17);
        String description;
        if (level instanceof Supported supported) {
            description = "supported %d".formatted(supported.version());
        } else if (level instanceof Unsupported unsupported) {
            description = "unsupported %d".formatted(unsupported.version());
        } else {
            description = "unknown";
        }
        assertEquals("supported 17", description);
    }

    @Test
    public void emitsJava17ClassFiles() throws IOException {
        assertEquals(JAVA_17_CLASS_FILE_MAJOR_VERSION, majorVersionOf(ClassForJavaJavaDoc.class));
    }

    private static int majorVersionOf(Class<?> clazz) throws IOException {
        String resource = "/" + clazz.getName().replace('.', '/') + ".class";
        try (InputStream in = clazz.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("class file not found on classpath: " + resource);
            }
            DataInputStream data = new DataInputStream(in);
            int magic = data.readInt();
            if (magic != 0xCAFEBABE) {
                throw new IOException("not a class file: " + resource);
            }
            data.readUnsignedShort();
            return data.readUnsignedShort();
        }
    }
}
