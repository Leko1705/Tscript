package com.tscript.intellij.project;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.jetbrains.jsonSchema.extension.JsonSchemaFileProvider;
import com.jetbrains.jsonSchema.extension.JsonSchemaProviderFactory;
import com.jetbrains.jsonSchema.extension.SchemaType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The schema of {@code tscript.toml}: the TOML support of the IDE completes and documents its
 * tables and keys with it. {@link TscriptTomlAnnotator} checks the file as the runtime reads it.
 */
public class TscriptTomlSchemaProviderFactory implements JsonSchemaProviderFactory {

    public static final String SCHEMA = "/schemas/tscript.schema.json";

    @Override
    public @NotNull List<JsonSchemaFileProvider> getProviders(@NotNull Project project) {
        return List.of(new Provider());
    }

    static final class Provider implements JsonSchemaFileProvider {

        @Override
        public boolean isAvailable(@NotNull VirtualFile file) {
            return TscriptProjectFiles.isToml(file);
        }

        @Override
        public @NotNull String getName() {
            return "Tscript project (tscript.toml)";
        }

        @Override
        public @Nullable VirtualFile getSchemaFile() {
            return JsonSchemaProviderFactory.getResourceFile(TscriptTomlSchemaProviderFactory.class, SCHEMA);
        }

        @Override
        public @NotNull SchemaType getSchemaType() {
            return SchemaType.embeddedSchema;
        }
    }
}
