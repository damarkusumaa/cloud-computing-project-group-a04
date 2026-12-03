$env:POSTGRES_PORT = "5433"
docker stop capstone-gitea-runner dep-risk-lab-workbench-1 2>$null
docker compose --env-file automation\common-infra\infrastructure\.env -f automation\common-infra\infrastructure\docker-compose.yml up -d gitea postgres keycloak registry
k3d cluster start capstone
kubectl config set-cluster k3d-capstone --server=https://127.0.0.1:6550
kubectl -n kube-system rollout restart deployment/coredns
kubectl -n kube-system rollout status deployment/coredns --timeout=60s
kubectl -n capstone get pods
