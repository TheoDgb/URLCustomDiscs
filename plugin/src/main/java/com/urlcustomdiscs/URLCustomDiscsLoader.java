package com.urlcustomdiscs;

import io.papermc.paper.plugin.loader.PluginClasspathBuilder;
import io.papermc.paper.plugin.loader.PluginLoader;
import io.papermc.paper.plugin.loader.library.impl.MavenLibraryResolver;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.RemoteRepository;

/**
 * Libraries the plugin needs at runtime, downloaded by Paper at startup instead of being packed
 * into the jar. Keep the versions in sync with build.gradle.kts.
 */
@SuppressWarnings("UnstableApiUsage")
public final class URLCustomDiscsLoader implements PluginLoader {

    @Override
    public void classloader(PluginClasspathBuilder classpathBuilder) {
        MavenLibraryResolver resolver = new MavenLibraryResolver();
        resolver.addRepository(new RemoteRepository.Builder(
                "central", "default", MavenLibraryResolver.MAVEN_CENTRAL_DEFAULT_MIRROR).build());
        // Reads the .tar.xz FFmpeg builds for Linux.
        resolver.addDependency(new Dependency(new DefaultArtifact("org.tukaani:xz:1.10"), null));
        classpathBuilder.addLibrary(resolver);
    }
}
