package meteorport.features.autologin;

import incari.framework.event.ChatEvent;
import incari.framework.event.ChatListener;
import incari.framework.event.Events;
import incari.framework.setting.BooleanSetting;
import incari.framework.setting.StringSetting;
import java.util.Locale;
import java.util.regex.Pattern;
import meteorport.MeteorCategory;
import meteorport.MeteorGame;
import meteorport.MeteorModule;
import org.jspecify.annotations.Nullable;

/**
 * AutoLogin: registers and logs you in on auth servers by itself, DupersUnited's AutoLogin.
 *
 * <p>A cracked server asks in chat - a line naming {@code /register} or {@code /login} - and
 * the module answers it: on a register prompt it registers with the saved password for this
 * server (generating one the first time), on a login prompt it logs in with it, and only with
 * it. Passwords are kept in the profile, keyed by the server's address; nothing goes anywhere
 * but the server that asked.
 */
public final class AutoLogin extends MeteorModule {

    /** What a register prompt looks like: the mod's regexes, case and wording aside. */
    static final Pattern REGISTER = Pattern.compile("(?i)/reg(?:ister)?\\b");
    /** What a login prompt looks like. */
    static final Pattern LOGIN = Pattern.compile("(?i)/log(?:in)?\\b");
    /** How long a generated password is (the mod's twelve). */
    static final int PASSWORD_LENGTH = 12;

    private static final String PASSWORD_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

    private final BooleanSetting autoRegister = settings()
            .add(new BooleanSetting("auto-register", "Auto Register", true))
            .describedAs("Answer a register prompt by registering.");
    private final BooleanSetting autoLogin = settings()
            .add(new BooleanSetting("auto-login", "Auto Login", true))
            .describedAs("Answer a login prompt by logging in.");
    private final StringSetting password = settings()
            .add(new StringSetting("password", "Password", ""))
            .describedAs("The password to register with, shared per server; blank makes one.");

    /** The generated passwords, one {@code address password} line per server. */
    private final StringSetting saved =
            settings().add(new StringSetting("saved", "Saved passwords", "")).hidden();

    private String currentServer = "";

    public AutoLogin() {
        super("autologin", "Auto Login", "Registers and logs you in on auth servers by itself.", MeteorCategory.MISC);
        on(Events.CHAT_RECEIVE, (ChatListener) this::onChat);
        on(Events.JOIN, server -> currentServer = server == null ? "" : server);
    }

    private void onChat(ChatEvent chat) {
        String message = chat.message();
        if (message == null || message.isEmpty()) {
            return;
        }
        MeteorGame game = meteor();
        if (game == null || game.self() == null) {
            return;
        }
        String address = game.serverInfo();
        if (REGISTER.matcher(message).find() && autoRegister.get()) {
            String chosen = registerPassword(address);
            game.sendChat("/register " + chosen + " " + chosen);
            info("Registered account with a saved password.");
            return;
        }
        if (LOGIN.matcher(message).find() && autoLogin.get()) {
            String known = savedPassword(address);
            if (known == null) {
                info("No saved password found for this server yet.");
                return;
            }
            game.sendChat("/login " + known);
            info("Logging in with the saved password.");
        }
    }

    /** The setting's password when it isn't blank, else the one saved for this address, else null. */
    @Nullable
    String savedPassword(String address) {
        String typed = password.get();
        if (!typed.isBlank()) {
            return typed.trim();
        }
        String prefix = key(address) + " ";
        return saved.get()
                .lines()
                .filter(line -> line.startsWith(prefix))
                .map(line -> line.substring(prefix.length()))
                .findFirst()
                .orElse(null);
    }

    /** The saved password, or a new one that is saved before it's returned. */
    String registerPassword(String address) {
        String known = savedPassword(address);
        if (known != null) {
            return known;
        }
        String made = generate(PASSWORD_LENGTH);
        saved.set(saved.get() + key(address) + " " + made + "\n");
        return made;
    }

    private static String key(String address) {
        return address.toLowerCase(Locale.ROOT);
    }

    /** A password of {@code length} letters and digits, the mod's alphabet. */
    static String generate(int length) {
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder password = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            password.append(PASSWORD_ALPHABET.charAt(random.nextInt(PASSWORD_ALPHABET.length())));
        }
        return password.toString();
    }
}
