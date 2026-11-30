# Quarkus 4.0.1: NPE from the OpenTelemetry exporters when the application shuts down

With `quarkus-opentelemetry` on Quarkus 4.0.1, every shutdown logs `Exporter threw an Exception: java.lang.NullPointerException`
from the span and log record batch processors. The same app on 3.40.1.2 logs nothing.

## Reproduce

```shell
./mvnw test
grep -c "Exporter threw an Exception" target/surefire-reports/*-output.txt   # or just read the console
```

Or run the packaged app and stop it:

```shell
./mvnw package -DskipTests
java -jar target/quarkus-app/quarkus-run.jar   # then Ctrl-C (or kill -TERM)
```

No OTLP collector is needed (there is none listening on `localhost:4318` in the runs below).

## Verified results

| Setup | Warnings at shutdown |
|---|---|
| Quarkus 4.0.1, `./mvnw test` | 3 |
| Quarkus 4.0.1, packaged jar + SIGTERM | 2 (log exporter) |
| Quarkus 4.0.1, `quarkus.otel.logs.enabled=false` | 1 (span exporter) |
| Quarkus 4.0.1, `quarkus.otel.sdk.disabled=true` | 0 |
| Quarkus 4.0.1, traces + logs exporter `none` | 0 |
| Quarkus 3.40.1.2 (`-Dquarkus.platform.version=3.40.1.2`) | 0 |

## Analysis (from reading the 4.0.1 sources)

- `QuarkusContextManagerProvider.getContextManager()` returns a single field and `releaseContextManager()` sets it to `null`.
  `SmallRyeContextPropagationProcessor` registers `SmallRyeContextPropagationRecorder::releaseContextManager` to run on stop.
- On shutdown the OTel batch processors do a final flush. `VertxHttpSender.initiateSend` calls `Uni.createFrom().completionStage(...)`,
  whose Mutiny context propagation interceptor calls `SmallRyeContextManagerProvider.getManager().defaultThreadContext()`.
  By then the manager is `null`, hence the NPE.
- I have not traced the exact ordering of the OTel flush against the manager release; the stack trace and the results above are consistent with the flush running after the release.

## Output

```
WARNING [io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor$Worker] (BatchLogRecordProcessor_WorkerThread-1) Exporter threw an Exception: java.lang.NullPointerException: Cannot invoke "io.smallrye.context.SmallRyeContextManager.defaultThreadContext()" because the return value of "io.smallrye.context.SmallRyeContextManagerProvider.getManager()" is null
	at io.smallrye.context.SmallRyeThreadContext.getCurrentThreadContextOrDefaultContexts(SmallRyeThreadContext.java:160)
	at io.smallrye.mutiny.context.DefaultContextPropagationInterceptor.getThreadContext(DefaultContextPropagationInterceptor.java:12)
	at io.smallrye.mutiny.context.BaseContextPropagationInterceptor.decorate(BaseContextPropagationInterceptor.java:24)
	at io.smallrye.mutiny.infrastructure.Infrastructure.decorate(Infrastructure.java:168)
	at io.smallrye.mutiny.groups.UniCreate.completionStage(UniCreate.java:140)
	at io.quarkus.opentelemetry.runtime.exporter.otlp.sender.VertxHttpSender.initiateSend(VertxHttpSender.java:158)
	at io.quarkus.opentelemetry.runtime.exporter.otlp.sender.VertxHttpSender.send(VertxHttpSender.java:133)
	at io.opentelemetry.exporter.otlp.internal.HttpExporter.export(HttpExporter.java:91)
	at io.opentelemetry.exporter.internal.otlp.logs.LogReusableDataMarshaler.export(LogReusableDataMarshaler.java:57)
	at io.quarkus.opentelemetry.runtime.exporter.otlp.logs.VertxHttpLogRecordExporter.export(VertxHttpLogRecordExporter.java:24)
	at io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor$Worker.exportCurrentBatch(BatchLogRecordProcessor.java:301)
	at io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor$Worker.flush(BatchLogRecordProcessor.java:242)
	at io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor$Worker.run(BatchLogRecordProcessor.java:206)
	at java.base/java.lang.Thread.run(Thread.java:1474)
```
