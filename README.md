# Rate Limit Starter

A Spring Boot starter for rate limiting functionality using Bucket4j.

## Overview

This starter provides auto-configuration for rate limiting in Spring Boot applications using the Bucket4j library with Redis support.

## Features

- Easy integration with Spring Boot applications
- Built on Bucket4j for efficient token bucket rate limiting
- Redis support for distributed rate limiting
- Actuator integration for monitoring
- Micrometer metrics support

## Requirements

- Java 11 or higher
- Spring Boot 2.7.x
- Redis server (when using distributed rate limiting)

## Usage

Add this starter as a dependency to your Spring Boot application. The application should provide the Redis client dependency (e.g., Lettuce via `spring-boot-starter-data-redis`).

## Configuration

Configure rate limiting using application properties:

```properties
rate-limit.enabled=true
rate-limit.capacity=100
rate-limit.refill-tokens=100
rate-limit.refill-period-seconds=60
```

## Building

```bash
mvn clean install
```

## Deploy to Nexus

- **SNAPSHOT** (e.g. `1.0.0-SNAPSHOT`) → dev: `http://nexus-dev.acko.in:8080/repository/maven-snapshots/`
- **Release** (e.g. `1.0.0`) → prod: `https://nexus-prod.acko.in/repository/maven-releases/`

**1. Add credentials in `~/.m2/settings.xml`:**

```xml
<settings>
  <servers>
    <server>
      <id>release-dev</id>
      <username>YOUR_NEXUS_USER</username>
      <password>YOUR_NEXUS_PASSWORD</password>
    </server>
    <server>
      <id>release</id>
      <username>YOUR_NEXUS_USER</username>
      <password>YOUR_NEXUS_PASSWORD</password>
    </server>
  </servers>
</settings>
```

**2. Deploy (from `rate-limit-starter` directory):**

```bash
# Deploy SNAPSHOT to dev Nexus
mvn clean deploy -Dmaven.test.skip=true
```

For a **release** version, set version first then deploy:

```bash
mvn versions:set -DnewVersion=1.0.0
mvn clean deploy -Dmaven.test.skip=true
```

## Use in any service

Add the repository (if not already present) and dependency to your service `pom.xml`:

```xml
<repositories>
  <repository>
    <id>release-dev</id>
    <url>http://nexus-dev.acko.in:8080/repository/maven-releases/</url>
    <releases><enabled>true</enabled></releases>
    <snapshots><enabled>true</enabled></snapshots>
  </repository>
</repositories>

<dependencies>
  <dependency>
    <groupId>com.example</groupId>
    <artifactId>rate-limit-starter</artifactId>
    <version>1.0.0-SNAPSHOT</version>
  </dependency>
</dependencies>
```

For **SNAPSHOT** from dev Nexus, also add the snapshots repo (or a repo group that includes it):

```xml
<repository>
  <id>release-dev</id>
  <url>http://nexus-dev.acko.in:8080/repository/maven-snapshots/</url>
  <snapshots><enabled>true</enabled></snapshots>
  <releases><enabled>false</enabled></releases>
</repository>
```

Then configure `rate-limiting.*` in your `application.yml` (see project docs). No custom Java config needed when using the starter’s Redis auto-config.

## License

This project is licensed under the Apache License 2.0.
