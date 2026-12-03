kubectl top nodes
kubectl -n capstone get deployment capstone-app -o jsonpath="{.spec.template.spec.containers[0].resources}
"
kubectl -n argocd get deployment | Select-String "NAME|0/0"
