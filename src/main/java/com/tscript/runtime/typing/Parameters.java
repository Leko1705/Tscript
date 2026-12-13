package com.tscript.runtime.typing;

import java.util.*;

public class Parameters {

    public static final Parameters EMPTY = new Parameters();


    public static Parameters newInstance(){
        return new Parameters();
    }


    private final List<String> orderedParameterNames = new ArrayList<>();
    private final List<TObject> orderedDefaultList = new ArrayList<>();

    private final Map<String, TObject> defaultValues = new LinkedHashMap<>();

    private int lastNonDefinedParameter = -1;

    private boolean hasMutableDefault = false;

    private Parameters() {
    }

    public Parameters add(String name, TObject defaultValue) {
        if (defaultValue == null) {
            lastNonDefinedParameter = defaultValues.size();
        }
        if (isMutable(defaultValue)) hasMutableDefault = true;
        defaultValues.put(name, defaultValue);
        orderedParameterNames.add(name);
        orderedDefaultList.add(defaultValue);
        return this;
    }

    public int count(){
        return defaultValues.size();
    }

    public List<String> getNames() {
        return orderedParameterNames;
    }

    public boolean hasName(String name){
        return orderedParameterNames.contains(name);
    }

    /**
     * Returns the default values by parameter name. Mutable defaults
     * (arrays and dictionaries) are copied, so that each call gets its own.
     */
    public Map<String, TObject> toMap(){
        if (!hasMutableDefault) return new LinkedHashMap<>(defaultValues);
        Map<String, TObject> map = new LinkedHashMap<>();
        for (Map.Entry<String, TObject> entry : defaultValues.entrySet())
            map.put(entry.getKey(), fresh(entry.getValue()));
        return map;
    }

    public int getLastNonDefinedParameterIndex() {
        return lastNonDefinedParameter;
    }

    /**
     * Returns the default values of the parameters from the given index on.
     * Mutable defaults (arrays and dictionaries) are copied, so that each
     * call gets its own.
     */
    public List<TObject> getTail(int fromIndex){
        List<TObject> tail = orderedDefaultList.subList(fromIndex, orderedDefaultList.size());
        if (!hasMutableDefault) return tail;
        List<TObject> copy = new ArrayList<>(tail.size());
        for (TObject value : tail) copy.add(fresh(value));
        return copy;
    }

    /**
     * @return true if one of the default values is an array or a dictionary
     */
    public boolean hasMutableDefault() {
        return hasMutableDefault;
    }

    public static boolean isMutable(TObject value) {
        return value instanceof TArray || value instanceof TDictionary;
    }

    /**
     * Default values are constants, so containers in them only hold
     * constants and other containers: a deep copy of the containers suffices.
     */
    private static TObject fresh(TObject value) {
        if (value instanceof TArray array) {
            List<TObject> content = new ArrayList<>(array.getValue().size());
            for (TObject element : array.getValue()) content.add(fresh(element));
            return new TArray(content);
        }
        if (value instanceof TDictionary dictionary) {
            Map<TObject, TObject> content = new LinkedHashMap<>();
            for (Map.Entry<TObject, TObject> entry : dictionary.getValue().entrySet())
                content.put(entry.getKey(), fresh(entry.getValue()));
            return new TDictionary(content);
        }
        return value;
    }

    @Override
    public String toString() {
        return "Parameters{" +
                "defaultValues=" + defaultValues +
                '}';
    }

}
