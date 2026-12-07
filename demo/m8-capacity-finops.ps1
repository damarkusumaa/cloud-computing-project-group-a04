kubectl top nodes
kubectl -n capstone top pods
kubectl -n capstone get deployment capstone-app -o jsonpath="{.spec.template.spec.containers[0].resources}`n"
