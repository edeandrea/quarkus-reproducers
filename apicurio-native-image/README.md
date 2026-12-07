# Quarkus 4.0.1: native build of `quarkus-apicurio-registry-avro` fails

A minimal project with only `quarkus-messaging-kafka` and `quarkus-apicurio-registry-avro` (Quarkus 4.0.1, Apicurio Registry SDK 3.3.5)
fails `native-image` generation. There is no application code.

## Reproduce

Requires GraalVM/Mandrel 25 (verified with GraalVM CE 25.6.5.1) as `JAVA_HOME`/`native-image`:

```shell
./mvnw package -Dnative -DskipTests
```

## Two independent failures

1. `OAuth2Options.setFlow(OAuth2FlowType)` is unresolved. `VertXAuthFactory` in `apicurio-registry-java-sdk-adapter-vertx` still calls it,
   but Vert.x 5.2.3 (`vertx-auth-oauth2`) no longer has it:

   ```
   Caused by: UnresolvedElementException: Discovered unresolved method during parsing: io.vertx.ext.auth.oauth2.OAuth2Options.setFlow(io.vertx.ext.auth.oauth2.OAuth2FlowType).
   This error is reported at image build time because class io.apicurio.registry.client.common.auth.VertXAuthFactory is registered for linking at image build time ...
   ```

   Fixed on Apicurio `main` by https://github.com/Apicurio/apicurio-registry/pull/10779 (issue #10442), but 3.3.5 and 3.3.6 still contain the call.
   The 3.3.x backport is https://github.com/Apicurio/apicurio-registry/pull/11108 (open).

2. `NoClassDefFoundError: io/kiota/http/jdk/JDKRequestAdapter`. `quarkus-apicurio-registry-common` excludes `io.kiota:kiota-http-jdk`,
   but `apicurio-registry-java-sdk-adapter-jdk` is still on the classpath and `JdkAdapterFactory$JdkOAuth2RequestAdapter` extends `JDKRequestAdapter`.
   native-image fails while registering that class's declared types:

   ```
   cause 1java.lang.NoClassDefFoundError: io/kiota/http/jdk/JDKRequestAdapter
   	at ...ReflectionDataBuilder.registerAllDeclaredClasses(ReflectionDataBuilder.java:270)
   Caused by: java.lang.ClassNotFoundException: io.kiota.http.jdk.JDKRequestAdapter
   ```

The two are independent: adding an exclusion for `io.apicurio:apicurio-registry-java-sdk-adapter-jdk` on `quarkus-apicurio-registry-avro` removes failure 2,
and the build then fails only with failure 1.

The same app builds fine on the JVM (`./mvnw package`).
