# Contributing & Deploying rate-limit-starter

## Prerequisites

- Java 11+
- Maven 3.6+
- Git
- Nexus credentials (for deploy)

## Development

```bash
# Clone the repo
git clone https://github.com/ackotech/acko-platform-rate-limit-starter.git
cd acko-platform-rate-limit-starter

# Build
mvn clean compile

# Run tests
mvn test
```

## Deploy to Nexus

### 1. Configure Maven settings

Add Nexus credentials to `~/.m2/settings.xml`. Create the file if it doesn't exist:

```xml
<settings xmlns="http://maven.apache.org/SETTINGS/1.0.0"
          xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
          xsi:schemaLocation="http://maven.apache.org/SETTINGS/1.0.0
                              https://maven.apache.org/xsd/settings-1.0.0.xsd">
  <servers>
    <server>
      <id>release</id>
      <username>YOUR_NEXUS_USERNAME</username>
      <password>YOUR_NEXUS_PASSWORD</password>
    </server>
  </servers>
</settings>
```

> **Note:** Get Nexus credentials from your platform/infra team. The `release` server id must match the `distributionManagement` in `pom.xml`.

### 2. Bump version (if releasing)

Edit `pom.xml` and update the `<version>` (e.g. `1.0.9` → `1.0.10`).

### 3. Deploy

```bash
mvn clean deploy -Dmaven.test.skip=true
```

- **Release builds** (non-SNAPSHOT) → `https://nexus-prod.acko.in/repository/maven-releases/`
- **Snapshot builds** → `http://nexus-dev.acko.in:8080/repository/dev-snapshots/`

## Workflow for Team Members

1. **Clone** the repo
2. **Create a branch** for your feature: `git checkout -b feature/your-feature`
3. **Make changes** and commit: `git add . && git commit -m "Description"`
4. **Push** and open a Pull Request to `main`
5. **After PR merge**, bump version and run `mvn clean deploy` to publish to Nexus

## CI/CD (Optional)

To automate deploy on merge to `main`, you can add a GitHub Action that runs `mvn deploy` using a secret for Nexus credentials. See `.github/workflows/` examples for Maven deploy.
