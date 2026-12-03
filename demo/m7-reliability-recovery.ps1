Get-ChildItem .\backups\*.dump | Select-Object Name, Length, LastWriteTime
docker exec capstone-postgres psql -U capstone -d capstone_restore_validation -c "\dt"
docker exec capstone-postgres psql -U capstone -d capstone_restore_validation -c "SELECT (SELECT count(*) FROM ticket_type) AS types, (SELECT count(*) FROM orders WHERE status='PAID') AS paid_orders, (SELECT SUM(amount) FROM orders WHERE status='PAID') AS revenue, (SELECT count(*) FROM ticket) AS tickets;"
