git ls-files | Select-String "secret|\.env"
Get-Content .\deployment\gitops\base\secret.example.yaml
docker compose --env-file automation\common-infra\infrastructure\.env -f automation\common-infra\infrastructure\docker-compose.yml ps --format "table {{.Names}}\t{{.Ports}}"
