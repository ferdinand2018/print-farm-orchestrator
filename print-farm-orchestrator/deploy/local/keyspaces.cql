CREATE KEYSPACE IF NOT EXISTS print_farm WITH replication = {'class': 'NetworkTopologyStrategy', 'datacenter1': '1'};
CREATE KEYSPACE IF NOT EXISTS telemetry_test WITH replication = {'class': 'NetworkTopologyStrategy', 'datacenter1': '1'};
