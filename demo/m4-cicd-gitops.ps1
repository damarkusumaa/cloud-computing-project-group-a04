curl.exe http://127.0.0.1:5001/v2/student/capstone-app/tags/list
kubectl -n argocd get applications.argoproj.io -o wide
kubectl -n capstone get deployment capstone-app -o jsonpath="{.spec.template.spec.containers[0].image}
"
