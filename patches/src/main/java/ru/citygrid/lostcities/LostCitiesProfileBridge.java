package ru.citygrid.lostcities;

import net.minecraftforge.fml.InterModComms;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.lang.reflect.Method;
import java.util.function.Consumer;
import java.util.function.Function;

/** Registers CityGrid profiles through Lost Cities' public pre-profile IMC API.
 * Reflection keeps Lost Cities out of the compile classpath while mods.toml
 * still declares it as a required runtime dependency.
 */
public final class LostCitiesProfileBridge {
    private static final String LOST_CITIES_MOD_ID = "lostcities";
    private static final String GET_LOST_CITIES_PRE = "getLostCitiesPre";

    private LostCitiesProfileBridge() { }

    /** Returns the profile currently assigned by Lost Cities to the Overworld. */
    public static boolean isProfileActive(String profileName) {
        try {
            Class<?> config = Class.forName("mcjty.lostcities.setup.Config");
            Method getProfile = config.getMethod("getProfileForDimension", ResourceKey.class);
            Object activeProfile = getProfile.invoke(null, Level.OVERWORLD);
            return profileName.equals(activeProfile);
        } catch (ClassNotFoundException exception) {
            return false;
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Не удалось определить активный профиль Lost Cities", exception);
        }
    }

    public static void registerProfiles() {
        InterModComms.sendTo(LOST_CITIES_MOD_ID, GET_LOST_CITIES_PRE,
            () -> (Function<Object, Void>) lostCitiesPre -> {
                try {
                    // Use the public API interface: the concrete implementation is package-private.
                    Class<?> preApi = Class.forName("mcjty.lostcities.api.ILostCitiesPre");
                    Method register = preApi.getMethod("registerProfileSetupCallback", Consumer.class);
                    register.invoke(lostCitiesPre, (Consumer<Object>) setup -> {
                        registerProfile(setup, "mikhaylovsk_exact",
                            "Михайловск — точная OSM-карта (размещение относительно спавна)",
                            "standard", 0.0);
                        registerProfile(setup, "mikhaylovsk_procedural",
                            "Михайловск — процедурный город с архитектурой CityGrid",
                            "mikhaylovsk_procedural", 0.012);
                    });
                } catch (ReflectiveOperationException exception) {
                    throw new IllegalStateException("Не удалось зарегистрировать профили CityGrid в Lost Cities", exception);
                }
                return null;
            });
    }

    /**
     * Lost Cities 1.20.1 runs its initial ProfileSetup.setupProfiles() from its
     * constructor, before the FMLConstructModEvent IMC handshake is delivered.
     * Our profile callback is therefore queued after the first profile dump.
     * Re-run the public setup routine during FMLCommonSetup so the callback is
     * applied and both profiles are added to STANDARD_PROFILES and written to
     * config/lostcities/profiles/*.json before the world-creation GUI is used.
     */
    public static void finalizeProfileRegistration() {
        try {
            Class<?> profileSetup = Class.forName("mcjty.lostcities.config.ProfileSetup");
            Method setupProfiles = profileSetup.getMethod("setupProfiles");
            setupProfiles.invoke(null);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(
                "Не удалось записать JSON-профили CityGrid в config/lostcities/profiles", exception);
        }
    }

    private static void registerProfile(Object setup, String name, String description,
                                        String worldStyle, double cityChance) {
        try {
            Class<?> setupApi = Class.forName("mcjty.lostcities.api.ILostCityProfileSetup");
            Object profile = setupApi.getMethod("createProfile", String.class, String.class)
                .invoke(setup, name, "default");

            Class<?> profileApi = Class.forName("mcjty.lostcities.api.ILostCityProfile");
            invoke(profileApi, profile, "setDescription", new Class<?>[]{String.class}, description);
            invoke(profileApi, profile, "setWorldStyle", new Class<?>[]{String.class}, worldStyle);
            // Method name is spelled 'setCityChancle' in Lost Cities 1.20.1 API.
            invoke(profileApi, profile, "setCityChancle", new Class<?>[]{double.class}, cityChance);
            invoke(profileApi, profile, "setRuinChance", new Class<?>[]{float.class, float.class, float.class},
                0.0f, 0.0f, 0.0f);
            invoke(profileApi, profile, "setGroundLevel", new Class<?>[]{int.class}, 71);
            invoke(profileApi, profile, "setCityLevelHeights",
                new Class<?>[]{int.class, int.class, int.class, int.class,
                    int.class, int.class, int.class, int.class},
                75, 83, 91, 99, 107, 115, 123, 131);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Не удалось создать профиль Lost Cities: " + name, exception);
        }
    }

    private static void invoke(Class<?> api, Object target, String method,
                               Class<?>[] parameterTypes, Object... arguments)
            throws ReflectiveOperationException {
        Method found = api.getMethod(method, parameterTypes);
        found.invoke(target, arguments);
    }
}
