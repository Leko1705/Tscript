package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.*;

import java.util.LinkedHashMap;
import java.util.List;

public final class NativeVersion extends NativeFunction {

    @Override
    public String getName() {
        return "version";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        return new TDictionary(getVersionData());
    }

    /** The version of this Tscript implementation. */
    public static final int MAJOR = 1, MINOR = 3, PATCH = 0;
    public static final int DAY = 10, MONTH = 12, YEAR = 2026;
    public static final String TYPE = "Java";

    public static String full() {
        return "TScript version " + MAJOR + "." + MINOR + "." + PATCH + " (" + TYPE + " implementation)"
                + " - released " + DAY + "." + MONTH + "." + YEAR
                + " - (C) Lennart K\u00f6hler 2024-" + YEAR;
    }

    private static LinkedHashMap<TObject, TObject> getVersionData(){
        // the keys of the reference implementation
        LinkedHashMap<TObject, TObject> data = new LinkedHashMap<>();
        data.put(new TString("type"), new TString(TYPE));
        data.put(new TString("major"), new TInteger(MAJOR));
        data.put(new TString("minor"), new TInteger(MINOR));
        data.put(new TString("patch"), new TInteger(PATCH));
        data.put(new TString("day"), new TInteger(DAY));
        data.put(new TString("month"), new TInteger(MONTH));
        data.put(new TString("year"), new TInteger(YEAR));
        data.put(new TString("full"), new TString(full()));
        return data;
    }
}
