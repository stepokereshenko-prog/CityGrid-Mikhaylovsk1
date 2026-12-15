package ru.citygrid.lostcities;

import net.minecraftforge.fml.InterModComms;
import java.lang.reflect.Method;
import java.util.function.Consumer;
import java.util.function.Function;

/** Registers CityGrid profiles through Lost Cities' public pre-profile IMC API. */
public final class LostCitiesProfileBridge {
    private static final String LOST_CITIES_MOD_ID = "lostcities";
    private static final String GET_LOST_CITIES_PRE = "getLostCitiesPre";
    private LostCitiesProfileBridge() { }

    public static void registerProfiles() {
        InterModComms.sendTo(LOST_CITIES_MOD_ID, GET_LOST_CITIES_PRE,
            () -> (Function<Object, Void>) lostCitiesPre -> {
                try {
                    Method register = lostCitiesPre.getClass().getMethod("registerProfileSetupCallback", Consumer.class);
                    register.invoke(lostCitiesPre, (Consumer<Object>) setup -> {
                        registerProfile(setup, "mikhaylovsk_exact",
                            "Михайловск — точная OSM-карта (размещение относительно спавна)", "standard", 0.0);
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

    private static void registerProfile(Object setup, String name, String description,
                                        String worldStyle, double cityChance) {
        try {
            Object profile = setup.getClass().getMethod("createProfile", String.class, String.class)
                .invoke(setup, name, "default");
            invoke(profile, "setDescription", new Class<?>[]{String.class}, description);
            invoke(profile, "setWorldStyle", new Class<?>[]{String.class}, worldStyle);
            // The public Lost Cities 1.20.1 API contains this exact spelling.
            invoke(profile, "setCityChancle", new Class<?>[]{double.class}, cityChance);
            invoke(profile, "setRuinChance", new Class<?>[]{float.class, float.class, float.class}, 0.0f, 0.0f, 0.0f);
            invoke(profile, "setGroundLevel", new Class<?>[]{int.class}, 71);
            invoke(profile, "setCityLevelHeights",
                new Class<?>[]{int.class,int.class,int.class,int.class,int.class,int.class,int.class,int.class},
                75,83,91,99,107,115,123,131);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Не удалось создать профиль Lost Cities: " + name, exception);
        }
    }

    private static void invoke(Object target, String method, Class<?>[] parameterTypes, Object... arguments)
            throws ReflectiveOperationException {
        target.getClass().getMethod(method, parameterTypes).invoke(target, arguments);
    }
}
