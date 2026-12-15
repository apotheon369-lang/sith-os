package java.lang.invoke;
/** compile-time stand-in (android.jar lacks it); d8 desugars lambdas, so this is never dexed */
public class LambdaMetafactory {
    public static CallSite metafactory(MethodHandles.Lookup l, String n, MethodType t, MethodType s, MethodHandle h, MethodType i) { return null; }
    public static CallSite altMetafactory(MethodHandles.Lookup l, String n, MethodType t, Object... a) { return null; }
}
