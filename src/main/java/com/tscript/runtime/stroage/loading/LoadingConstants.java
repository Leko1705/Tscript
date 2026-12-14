package com.tscript.runtime.stroage.loading;

public interface LoadingConstants {

    int MAGIC_NUMBER = 0xDEAD;

    /**
     * The oldest supported major bytecode version. Version 3 added the native table
     * (natives declare their parameters in Tscript; LOAD_NATIVE indexes the table). Version 8
     * pushes arguments and the items of Array and Dictionary literals from left to right, version
     * 9 the container before the key (and the value) of a container access, version 10 adds
     * DUP2 and SWAP (compound assignments evaluate their target once), version 11 replaces SWAP by
     * ROT (assignments evaluate the value before the target, as in the reference implementation).
     * Version 14 replaces USE and USE_MEMBERS by CHECK_USED and gives the globals specs
     * (visibility and mutability, as class members). Version 15 addresses the globals of a module
     * with two bytes (LOAD_GLOBAL, STORE_GLOBAL), so that a module can have more than 128 of them.
     */
    int MIN_MAJOR_VERSION = 15;

    int
            POOL_TYPE_INT = 0,
            POOL_TYPE_REAL = 1,
            POOL_TYPE_STRING = 2,
            POOL_TYPE_BOOL = 3,
            POOL_TYPE_NULL = 4,
            POOL_TYPE_RANGE = 5,
            POOL_TYPE_ARRAY = 6,
            POOL_TYPE_DICTIONARY = 7,
            POOL_TYPE_UTF8 = 11;


}
