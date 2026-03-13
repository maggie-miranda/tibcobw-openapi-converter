# TIBCO BW → OpenAPI Converter

Converts **TIBCO BusinessWorks 5.x** project artefacts — `.wsdl`, `.xsd`, and `.process` files — into **OpenAPI Specification 3.1** documents (YAML or JSON).

---

## Requirements

| Tool | Version |
|------|---------|
| Java | 21+ |
| Gradle | 8.8+ (or 9.x) |

Set `JAVA_HOME` before running any Gradle command:

```bash
export JAVA_HOME=/path/to/jdk-21
export PATH=$JAVA_HOME/bin:$PATH
```

---

## Build

### Compile

```bash
gradle compileJava
```

### Run tests

```bash
gradle test
```

Test results are written to `build/reports/tests/test/index.html`.

### Build the library JAR

```bash
gradle build
```

Output: `build/libs/tibco-bw-oas-converter-0.1.0-SNAPSHOT.jar`

The build also produces `-sources.jar` and `-javadoc.jar` alongside the main artefact.

### Publish to local Maven repository

```bash
gradle publishToMavenLocal
```

Installs the library under `~/.m2/repository/com/example/tibco/tibco-bw-oas-converter/`.

---

## Using the CLI

Build a runnable JAR first (or use the `run` task — see below), then invoke `ConverterCli`:

```bash
java -cp build/libs/tibco-bw-oas-converter-0.1.0-SNAPSHOT.jar \
     com.example.tibco.converter.ConverterCli \
     --input  /path/to/tibco-bw-project \
     --output /path/to/output-dir \
     --format yaml
```

### Options

| Flag | Required | Description |
|------|----------|-------------|
| `--input <dir>` | yes | Root directory of the TIBCO BW project |
| `--output <dir>` | yes | Directory where OAS files will be written |
| `--format yaml\|json\|both` | no | Output format (default: `yaml`) |
| `--fail-on-warning` | no | Exit with code `2` when warnings are produced |

### Exit codes

| Code | Meaning |
|------|---------|
| `0` | Success |
| `1` | Error (missing args, parse failure, I/O error) |
| `2` | Warnings produced and `--fail-on-warning` was set |

### Example

```bash
java -cp build/libs/tibco-bw-oas-converter-0.1.0-SNAPSHOT.jar \
     com.example.tibco.converter.ConverterCli \
     --input  ~/projects/my-bw-app \
     --output ~/oas-output \
     --format both \
     --fail-on-warning
```

Generates `<ServiceName>.yaml` and `<ServiceName>.json` in `~/oas-output/` — one file per discovered service.

---

## Using as a Gradle plugin dependency

Add the library to any Gradle project that needs programmatic conversion:

### `build.gradle` (Groovy DSL)

```groovy
repositories {
    mavenLocal()        // if published locally
    mavenCentral()
}

dependencies {
    implementation 'com.example.tibco:tibco-bw-oas-converter:0.1.0-SNAPSHOT'
}
```

### `build.gradle.kts` (Kotlin DSL)

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation("com.example.tibco:tibco-bw-oas-converter:0.1.0-SNAPSHOT")
}
```

### Add a custom Gradle task to your project

```groovy
// build.gradle
import com.example.tibco.converter.ConverterFacade
import com.example.tibco.converter.ConversionOptions

tasks.register('generateOas') {
    group = 'documentation'
    description = 'Convert TIBCO BW interfaces to OpenAPI 3.1'

    doLast {
        def result = new ConverterFacade().convert(
            file('src/main/tibco').toPath(),
            ConversionOptions.defaults(file("$buildDir/oas").toPath())
        )
        result.warnings().forEach { println "WARN: $it" }
        result.generatedFiles().forEach { println "Generated: $it" }
        if (!result.success()) {
            throw new GradleException('OAS conversion failed')
        }
    }
}
```

---

## Programmatic API

```java
import com.example.tibco.converter.ConverterFacade;
import com.example.tibco.converter.ConversionOptions;
import com.example.tibco.converter.ConversionResult;
import java.nio.file.Path;

Path input  = Path.of("/path/to/tibco-bw-project");
Path output = Path.of("/path/to/output");

ConversionResult result = new ConverterFacade().convert(
    input,
    ConversionOptions.defaults(output)          // YAML, one file per service
);

result.warnings().forEach(System.out::println);
result.generatedFiles().forEach(System.out::println);
```

`ConversionOptions` lets you control output format and error handling:

```java
new ConversionOptions(
    ConversionOptions.OutputFormat.BOTH,   // YAML + JSON
    Path.of("/output"),
    true,                                   // failOnWarning
    true                                    // generateOneFilePerService
)
```

---

## Input project structure

The converter scans any directory tree recursively. Recognised file types:

| Extension | What it contains |
|-----------|-----------------|
| `.wsdl` | TIBCO service interface (WSDL 1.1, SOAP or HTTP binding) |
| `.xsd` | XML Schema type definitions |
| `.process` | TIBCO BW process definition (HTTP inbound activities) |
| `.xml` | Connector descriptors (`HTTPConnector`, `RESTService`, `HTTPClient`) |

A typical TIBCO BW project layout looks like:

```
my-bw-app/
├── schemas/
│   ├── CommonTypes.xsd
│   └── OrderTypes.xsd
├── wsdl/
│   └── OrderService.wsdl
└── processes/
    └── orders/
        ├── CreateOrder.process
        └── GetOrder.process
```

---

## Output

One `.yaml` (or `.json`) file is generated per discovered service:

```
output/
├── OrderService.yaml
└── CustomerService.yaml
```

Each file is a valid OAS 3.1 document:

```yaml
openapi: 3.1.0
info:
  title: OrderService
  version: 1.0.0
servers:
  - url: http://localhost:8080/api/v1/orders
paths:
  /create-order:
    post:
      operationId: createOrder
      ...
components:
  schemas:
    Order:
      type: object
      ...
```

---

## How it works

```
Scanner
  └─ finds .wsdl / .xsd / .process / connector .xml files

XsdParser        (runs first — populates shared schema registry)
  └─ Apache xmlschema-core

WsdlParser       (runs second — resolves XSD refs from registry)
  └─ wsdl4j

BwProcessParser  (runs last — resolves both XSD and WSDL refs)
  └─ DOM / StAX

SchemaMapper + OperationMapper
  └─ internal model → swagger-core OAS 3.1 object graph

OasDocumentGenerator + OasSerializer
  └─ swagger-core Yaml31 / Json31 → .yaml / .json files

OasValidator
  └─ round-trips output through swagger-parser to catch broken $refs
```

---

## Development

### Project structure

```
src/
├── main/java/com/example/tibco/converter/
│   ├── scanner/          ProjectFileScanner, ScanResult
│   ├── model/            ServiceDefinition, OperationDefinition,
│   │                     ParameterDefinition, SchemaDefinition, ParseContext
│   ├── parser/           XsdParser, WsdlParser, BwProcessParser
│   ├── mapper/           SchemaMapper, OperationMapper
│   ├── generator/        OasDocumentGenerator, OasSerializer, OasValidator
│   ├── ConverterFacade   (orchestrator)
│   ├── ConverterCli      (main entry point)
│   ├── ConversionOptions
│   └── ConversionResult
└── test/
    ├── java/             ParseContextTest, XsdParserTest, WsdlParserTest,
    │                     BwProcessParserTest, SchemaMapperTest,
    │                     OperationMapperTest, ConverterFacadeIntegrationTest
    └── resources/samples/tibco-bw-project/   (fixture project)
```

### Key dependencies

| Library | Purpose |
|---------|---------|
| `wsdl4j` | Parse WSDL 1.1 files |
| `xmlschema-core` | Parse XSD files |
| `swagger-core` | Build and serialize OAS 3.1 models |
| `swagger-parser` | Validate generated OAS documents |
| `jackson-dataformat-yaml` | YAML serialization |
| `lombok` | Boilerplate reduction on model classes |
| `slf4j` | Logging facade |
