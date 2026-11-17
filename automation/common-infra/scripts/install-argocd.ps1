. "$PSScriptRoot\_common.ps1"
kubectl create namespace argocd --dry-run=client -o yaml | kubectl apply -f -
kubectl apply -n argocd --server-side --force-conflicts -f "https://raw.githubusercontent.com/argoproj/argo-cd/stable/manifests/install.yaml"
kubectl -n argocd rollout status deployment/argocd-server --timeout=300s
kubectl apply -f (Join-Path $RootDir 'templates\argocd\application.yaml')
kubectl -n argocd get applications.argoproj.io
