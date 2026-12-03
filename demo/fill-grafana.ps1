docker start capstone-prometheus capstone-grafana
docker restart capstone-prometheus
Start-Sleep -Seconds 12
1..3 | ForEach-Object {
  1..20 | ForEach-Object { $null = Invoke-RestMethod -Headers @{Host="capstone.localhost"} "http://127.0.0.1:8088/api/ticket-types" }
  Start-Sleep -Seconds 10
}
(Invoke-RestMethod "http://127.0.0.1:9090/api/v1/targets").data.activeTargets | Select-Object scrapePool, scrapeUrl, health | Format-Table -AutoSize
