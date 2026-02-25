# GitHub & Nexus Setup Guide

## Step 1: Push to ackotech/acko-platform-rate-limit-starter

From the `rate-limit-starter` directory:

```bash
cd /Users/nikhil.gupta_int/Desktop/central_platform/rate-limit-package/rate-limit-starter

# Stage all changes
git add .
git status   # review what will be committed

# Commit
git commit -m "Rate limit starter 1.0.9: JWT Bearer fallback, New Relic, MONITOR mode"

# Add the new ackotech remote
git remote add acko https://github.com/ackotech/acko-platform-rate-limit-starter.git

# Push (ensure the repo exists and is empty or has matching history)
git push acko main
```

To make `acko` the default remote:

```bash
git remote remove origin
git remote rename acko origin
git push -u origin main
```

---

## Step 2: Add Team Members on GitHub

1. Go to **https://github.com/ackotech/acko-platform-rate-limit-starter**
2. **Settings** → **Collaborators** (or **Manage access**)
3. Click **Add people** and invite by GitHub username or email
4. They accept the invite and get **Write** access (can push, create branches, open PRs)

---

## Step 3: Nexus Deploy for Team Members

Each developer needs Nexus credentials in `~/.m2/settings.xml`:

```xml
<settings>
  <servers>
    <server>
      <id>release</id>
      <username>nexus_username</username>
      <password>nexus_password</password>
    </server>
    <server>
      <id>dev-snapshots</id>
      <username>nexus_username</username>
      <password>nexus_password</password>
    </server>
  </servers>
</settings>
```

Get credentials from your infra/platform team. The server ids `release` and `dev-snapshots` must match the `distributionManagement` in `pom.xml`.

---

## Step 4: Team Workflow

| Action | Command |
|--------|---------|
| Clone | `git clone https://github.com/ackotech/acko-platform-rate-limit-starter.git` |
| Create branch | `git checkout -b feature/xyz` |
| Build | `mvn clean compile` |
| Test | `mvn test` |
| Deploy to Nexus | `mvn clean deploy -Dmaven.test.skip=true` |
