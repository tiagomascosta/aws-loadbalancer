# CNV load balancer (Java)

Course project: an HTTP **load balancer** for image processing and ray tracing workloads, with **EC2 VM workers**, optional **AWS Lambda** offload, **CloudWatch** metrics, **DynamoDB** instrumentation, and a separate **autoscaler** process that can scale EC2 instances based on CPU.

## Repository layout

| Path | Purpose |
|------|--------|
| `pom.xml` | Maven **aggregator** — builds all modules in one `mvn` run |
| `cnv/components/load-balancer` | Load balancer (`pt.ulisboa.tecnico.cnv.loadbalancer.LoadBalancer`), port **8080** |
| `cnv/components/vm-worker` | Multi-module worker: **webserver**, **raytracer**, **imageproc**, **javassist** (bytecode metrics), **dynamodb** |
| `cnv/components/auto-scaling-group` | Standalone **AutoScaler** (EC2 scale up/down using CloudWatch CPU) |
| `cnv/scripts` | Bash helpers to launch EC2, install Java/Maven on instances, deploy zips |
| `inputs-examples` | Sample scene, texture, and image inputs for the ray tracer and tests |
| `cnv/tests` | Shell tests, JSON payloads, and optional **Node** client under `manual-fetch-client` |
| `cnv/regression-analysis` | Optional Python tools (Selenium load script, sklearn regression); paths are **relative** to this repo |

## Requirements

- **JDK 11+** (several modules compile with Java 11). **Apache Maven must run on that JDK** — run `mvn -version` and confirm Java 11 or newer. If it shows Java 8, the build fails with errors like `invalid target release: 11`.
- **AWS account** and credentials with permissions for EC2, Lambda, CloudWatch, DynamoDB as used by the code.
- **Apache Maven 3.6+**

If your default `mvn` uses an older JDK (common when Java 8 is the default), point `JAVA_HOME` at JDK 11+ before building:

```bash
export JAVA_HOME=/usr/lib/jvm/jdk-22.0.1   # example; use your JDK 11+ path
mvn -DskipTests package
```

## Configuration and secrets

### `.env` (not committed)

1. Copy `.env.example` to `.env` at the **repository root** (same directory as this `README`).
2. Fill in AWS keys, region, SSH key path, security group, and key pair name.

### How Java loads AWS credentials

`LoadBalancer` and `AutoScaler` use the AWS SDK **`DefaultCredentialsProvider`**: they read credentials from the **environment** (`AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`), from `~/.aws/credentials`, or from an **instance role** on EC2.

The **autoscaler** also requires:

- `AWS_SECURITY_GROUP` — EC2 security group id or name used when launching instances  
- `AWS_KEYPAIR_NAME` — EC2 key pair name  

### Shell scripts

`cnv/scripts/config.sh` loads `$REPO_ROOT/.env` when you `source` it (the launch/install scripts do this). Export variables before running `aws` or `java` locally if you do not use `.env`.

### Security

If this repository was ever pushed with **hard-coded AWS keys**, **rotate those keys in IAM** and delete the old access keys. Git history may still contain the old values.

## Build

**Before `mvn`:** run `mvn -version` and confirm **Java 11+**; if it shows 8, set `JAVA_HOME` (see Requirements) — otherwise the build fails with `invalid target release: 11`.

From the repository root:

```bash
mvn -DskipTests package
```

Artifacts (fat JARs with dependencies) are produced under each module’s `target/` directory after a successful build, for example:

- `cnv/components/load-balancer/target/loadbalancer-1.0-SNAPSHOT-jar-with-dependencies.jar`
- `cnv/components/auto-scaling-group/target/autoscaler-1.0-SNAPSHOT-jar-with-dependencies.jar`
- `cnv/components/vm-worker/webserver/target/webserver-1.0.0-SNAPSHOT-jar-with-dependencies.jar`

## Run locally (short)

After a successful `mvn package`, the load balancer fat JAR includes a `Main-Class` manifest entry, so you can run:

```bash
cd cnv/components/load-balancer
java -jar target/loadbalancer-1.0-SNAPSHOT-jar-with-dependencies.jar
```

Use a **Java 11+** `java` on your `PATH` (same major version family as the build is safest). The server listens on **8080** and exposes routes such as `/test`, `/blurimage`, `/enhanceimage`, `/raytracer`, `/addinstance`, `/removeinstance` (see `LoadBalancer.java`). Routes that call **AWS** (Lambda, CloudWatch, etc.) need valid credentials or an instance role; `/test` is a simple health-style check that does not require AWS.

**VM worker:** not `java -jar` — use `java -cp .../webserver-1.0.0-SNAPSHOT-jar-with-dependencies.jar pt.ulisboa.tecnico.cnv.webserver.WebServer` plus **AWS** (DynamoDB at startup); copy the exact `-cp`/`-javaagent` line from `cnv/scripts/install-vm-worker.sh`.

**Autoscaler:** `java -jar cnv/components/auto-scaling-group/target/autoscaler-1.0-SNAPSHOT-jar-with-dependencies.jar` with AWS credentials or an instance role.

## AWS deployment scripts

Scripts under `cnv/scripts/` expect:

- `aws` CLI and `jq` where used  
- A `.env` with `AWS_EC2_SSH_KEYPAR_PATH` pointing to your **`.pem`** file  
- Zips such as `cnv/components/vm-worker.zip` and `cnv/components/load-balancer.zip` if you use the install scripts — **create those zips yourself** from `cnv/components/vm-worker` and `cnv/components/load-balancer` (Maven does not generate them).

Install scripts use paths **relative to the repo** (no machine-specific `/Users/...` paths).

## License / course

Academic project (IST Técnico CNV-style); adapt reuse for your course policies.
