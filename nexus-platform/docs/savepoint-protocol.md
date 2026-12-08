# Flink Savepoint Protocol

## Pre-Deploy Rule

Before any Helm upgrade that changes `stream-processor`, capture a savepoint for each running job and deploy from that savepoint.

## Procedure

1. List active jobs:
   ```bash
   kubectl exec deploy/flink-jobmanager -- flink list
   ```
2. Trigger savepoints:
   ```bash
   kubectl exec deploy/flink-jobmanager -- flink savepoint <job-id> s3://nexus-flink-savepoints/
   ```
3. Store the returned savepoint path in the release metadata.
4. Run Helm upgrade with the savepoint path:
   ```bash
   helm upgrade stream-processor ./helm/charts/stream-processor \
     --set flink.restoreSavepointPath=s3://nexus-flink-savepoints/<savepoint-id>
   ```
5. Verify checkpoint recovery and alert-pipeline health before deleting old savepoints.

## Failure Handling

- If savepoint creation fails, stop the deployment.
- If restore fails, roll back to the previous image and restore from the pre-deploy savepoint.
- Checkpoint failures page the on-call route through the `FlinkCheckpointFailure` Prometheus alert.
