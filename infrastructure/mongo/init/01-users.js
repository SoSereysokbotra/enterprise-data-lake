// Creates the Claims system's users (spec §4.5, §13). Runs ONCE, when the container
// initialises an empty data volume (/docker-entrypoint-initdb.d). To re-run: remove the volume.
//
//   claims_app      claims-service at runtime: read/write on the claims database only.
//   claims_extract  the data platform's M1 extractor (direct MongoDB access; from M2 the
//                   Claims API is used instead): read-only on the claims database only.
//
// The root user (MONGO_INITDB_ROOT_USERNAME) is for administration only.
// Collections and indexes are created by claims-service on startup (spec §4.7), not here.

const required = (name) => {
  const value = process.env[name];
  if (!value) throw new Error(`${name} not set`);
  return value;
};

const dbName = required("CLAIMS_DB_NAME");
const claims = db.getSiblingDB(dbName);

claims.createUser({
  user: "claims_app",
  pwd: required("CLAIMS_APP_PASSWORD"),
  roles: [{ role: "readWrite", db: dbName }],
});

claims.createUser({
  user: "claims_extract",
  pwd: required("CLAIMS_EXTRACT_PASSWORD"),
  roles: [{ role: "read", db: dbName }],
});

print(`edl: created users claims_app, claims_extract in ${dbName}`);
