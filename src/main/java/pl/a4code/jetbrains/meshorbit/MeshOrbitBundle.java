package pl.a4code.jetbrains.meshorbit;

import com.intellij.DynamicBundle;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.PropertyKey;

final class MeshOrbitBundle {
    private static final String BUNDLE = "messages.MeshOrbitBundle";
    private static final DynamicBundle MESSAGES = new DynamicBundle(MeshOrbitBundle.class, BUNDLE);

    private MeshOrbitBundle() {
    }

    static @Nls String message(@PropertyKey(resourceBundle = BUNDLE) String key, Object... arguments) {
        return MESSAGES.getMessage(key, arguments);
    }
}
