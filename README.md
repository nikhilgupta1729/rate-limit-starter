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

## License

This project is licensed under the Apache License 2.0.
