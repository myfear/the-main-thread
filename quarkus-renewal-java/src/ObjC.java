import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.Arrays;

/** Java FFM bindings for the Objective-C calls used by this arm64 example. */
class ObjC {
    static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup RUNTIME = SymbolLookup.libraryLookup("/usr/lib/libobjc.A.dylib", Arena.global());
    private static final MemorySegment MESSAGE = RUNTIME.findOrThrow("objc_msgSend");
    private static final MethodHandle GET_CLASS = lookupFunction("objc_getClass");
    private static final MethodHandle SELECTOR = lookupFunction("sel_registerName");

    static SymbolLookup framework(String name) {
        return SymbolLookup.libraryLookup("/System/Library/Frameworks/" + name + ".framework/" + name, Arena.global());
    }

    private static MethodHandle lookupFunction(String name) {
        return LINKER.downcallHandle(RUNTIME.findOrThrow(name), FunctionDescriptor.of(JAVA_LONG, ADDRESS));
    }

    private static long lookup(MethodHandle function, String name) {
        try (var arena = Arena.ofConfined()) {
            long result = (long) function.invokeExact(arena.allocateFrom(name));
            return require(result, name);
        } catch (Throwable error) {
            throw new IllegalStateException("Cannot resolve " + name, error);
        }
    }

    static long cls(String name) {
        return lookup(GET_CLASS, name);
    }

    static long selector(String name) {
        return lookup(SELECTOR, name);
    }

    static MethodHandle message(FunctionDescriptor signature) {
        // objc_msgSend takes the receiver and selector before the method arguments.
        return LINKER.downcallHandle(MESSAGE, signature.insertArgumentLayouts(0, JAVA_LONG, JAVA_LONG));
    }

    // The simple calls here use only object handles, pointers and integer arguments.
    // Metal.readRGBA supplies its own descriptor for the by-value MTLRegion.
    private static MethodHandle simpleMessage(boolean returnsValue, int count) {
        var args = new MemoryLayout[count];
        Arrays.fill(args, JAVA_LONG);
        var signature = returnsValue ? FunctionDescriptor.of(JAVA_LONG, args) : FunctionDescriptor.ofVoid(args);
        return message(signature).asSpreader(long[].class, count);
    }

    static long get(long receiver, String name, long... args) {
        try {
            return (long) simpleMessage(true, args.length).invokeExact(receiver, selector(name), args);
        } catch (Throwable error) {
            throw new IllegalStateException(name, error);
        }
    }

    static void send(long receiver, String name, long... args) {
        try {
            simpleMessage(false, args.length).invokeExact(receiver, selector(name), args);
        } catch (Throwable error) {
            throw new IllegalStateException(name, error);
        }
    }

    static long nsString(String text) {
        try (var arena = Arena.ofConfined()) {
            return require(get(cls("NSString"), "stringWithUTF8String:", arena.allocateFrom(text).address()), "NSString");
        }
    }

    static String describe(long object) {
        long text = get(object, "description");
        long length = get(text, "lengthOfBytesUsingEncoding:", 4); // NSUTF8StringEncoding
        long bytes = require(get(text, "UTF8String"), "UTF-8 conversion");
        return MemorySegment.ofAddress(bytes).reinterpret(length + 1).getString(0);
    }

    static long require(long handle, String operation) {
        if (handle == 0) {
            throw new IllegalStateException(operation + " failed");
        }
        return handle;
    }
}
