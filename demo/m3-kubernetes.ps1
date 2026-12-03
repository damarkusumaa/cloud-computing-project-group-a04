kubectl get nodes -o wide
kubectl -n capstone get pods,svc,ingress,cm,secret
curl.exe -s -H "Host: capstone.localhost" http://127.0.0.1:8088/q/health/ready
