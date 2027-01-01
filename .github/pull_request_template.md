## Summary
<!-- Short description of what this small PR changes and why -->

## Checklist
- [ ] Commit messages follow Conventional Commits (`feat:`, `fix:`, `test:`, `ci:`, `docs:`, `chore:`)
- [ ] Only focused, small logical changes included in this PR
- [ ] Backend tests pass (`./mvnw -B verify`) — JaCoCo line coverage **>= 80%**
- [ ] PIT mutation score passes (`mutationCoverage`) — **>= 60%** on service layer
- [ ] Frontend build passes (`npm run build`)
- [ ] SonarQube Quality Gate checked (when `SONAR_TOKEN` is configured)
- [ ] No secrets, `.env` files, or API keys committed

## Verification
<!-- Paste key test output, screenshots, or API verification -->
