package app.lexo.common.reference;

import java.util.regex.Pattern;

public final class ReferenceId {

    private static final Pattern UUID_FORMAT =
            Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private ReferenceId() {
    }

    public static boolean isWellFormed(String value) {
        return UUID_FORMAT.matcher(value).matches();
    }
}
