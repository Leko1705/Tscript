package com.tscript.runtime.tni.natfuncs.std.threading;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeClass;
import com.tscript.runtime.tni.NativeObject;
import com.tscript.runtime.tni.natfuncs.std.HostFunction;
import com.tscript.runtime.typing.TBoolean;
import com.tscript.runtime.typing.TObject;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The Java implementation of {@code native class Lock} of the tdk (threading.tscript): a
 * reentrant lock. Tscript can not wait for other threads by itself, so taking and releasing
 * the lock are native; {@code synchronized} is written in Tscript.
 */
public final class LockClass extends NativeClass {

    @Override
    public String getName() {
        return "Lock";
    }

    @Override
    public NativeObject construct(Environment env, List<TObject> arguments) {
        return new LockObject();
    }

    static final class LockObject implements NativeObject {

        private final Members members = new Members();

        LockObject() {
            ReentrantLock lock = new ReentrantLock();
            members.defineMethod(new HostFunction("threading.Lock", "lock", (env, args) -> {
                lock.lockInterruptibly();
                return null;
            }));
            members.defineMethod(new HostFunction("threading.Lock", "tryLock", (env, args) -> TBoolean.of(lock.tryLock())));
            members.defineMethod(new HostFunction("threading.Lock", "unlock", (env, args) -> {
                if (!lock.isHeldByCurrentThread())
                    throw new HostFunction.Failure("the lock is not held by the current thread");
                lock.unlock();
                return null;
            }));
            members.defineMethod(new HostFunction("threading.Lock", "isLocked", (env, args) -> TBoolean.of(lock.isLocked())));
        }

        @Override
        public Members nativeMembers() {
            return members;
        }
    }
}
