Project scenario:

Simulate a financial or insurance company with multiple independent data sources.

Architecture:

flowchart TB
    A[Customer Database]
    B[Payment Database]
    C[Insurance Claims API]
    D[External Data Sources]

    A --> E[Apache NiFi / Python]
    B --> F[Debezium CDC]
    C --> E
    D --> E

    E --> G[Data Lake - Bronze]
    F --> H[Apache Kafka]
    H --> I[Spark Streaming]
    I --> G

    G --> J[Apache Spark]
    J --> K[Silver Layer]
    K --> L[Gold Layer]

    M[Apache Airflow] --> J
    L --> N[Hive / Analytics]
    L --> O[Business Intelligence]
  


Technology stack:
Component	Technology
Programming	Python, SQL
Ingestion	NiFi
Distributed processing	Spark
Distributed storage	Hadoop / HDFS
Streaming	Kafka
CDC	Debezium
Querying	Hive
Orchestration	Airflow
Cloud	Azure
Infrastructure	Docker
Monitoring	Prometheus + Grafana

What you should demonstrate:
- Multiple data source integration.
- Batch and real-time ingestion.
- Distributed processing.
- Data quality validation.
- Data partitioning and optimization.
- Failure handling and recovery.
- Monitoring and alerting.
- Unit and integration testing.
- Technical documentation.

This project maps directly to many of the company's responsibilities.

You don't need to implement every technology immediately. Introduce them progressively as you learn.
5. How I would prioritize your learning
Not every technology deserves equal attention.

Here is the order I recommend:
Technology	Priority	Target proficiency
Python	Critical	Advanced
SQL	Critical	Advanced
Apache Spark	Critical	Advanced
Hadoop / HDFS	Critical	Intermediate
Kafka	Critical	Intermediate
ETL/ELT	Critical	Advanced
Linux	High	Intermediate
NiFi	High	Intermediate
Airflow	High	Intermediate
Debezium / CDC	High	Intermediate
Hive	High	Intermediate
Azure	High	Intermediate
HBase	Medium	Basic–Intermediate
MongoDB	Medium	Intermediate
Zeppelin / JupyterHub	Low	Basic

A small distinction: Spark and Hadoop are not the same thing. Hadoop provides a broader distributed storage and resource-management ecosystem, while Spark is a distributed processing engine. You should understand how they work together.
6. What you already have and what you need to improve
Based on your previous projects and studies:
Area	Your current foundation
Python	Already familiar
Databases	Experience with PostgreSQL and database design
APIs	Experience with backend development
Microservices	Hands-on experience
Cloud	Studied and implemented in projects
Docker	Practical experience
Distributed systems	Exposure through microservices
DevOps	Learning and practical implementation
Big Data	Main learning gap
Data pipelines	Needs dedicated experience
Hadoop ecosystem	Needs dedicated experience
Kafka / CDC	Needs deeper Data Engineering practice

1. Project overview
Your main portfolio project
Enterprise Data Lake Platform
A scalable, distributed data platform for batch processing, real-time ingestion, and analytical data management.








bytewax.io


Business scenario

Imagine an insurance company called Nexus Insurance.

The company has several independent systems:
- Customer Management System
- Insurance Policy Management System
- Payment Management System
- Claims Management System
Each system has its own database, structure, and update frequency.

The problem is that the company cannot easily analyze information across all these systems.

For example:
- How many customers have active insurance policies?
- How much money did the company receive this month?
- Which types of insurance generate the most claims?
- How long does it take to process an insurance claim?
- Which customers have overdue payments?
Your job is to build a centralized Data Lake Platform that integrates all these systems and makes their data available for analytics.

2. What exactly are you building?
Think of this platform as five major engineering layers.








blog.sidetrek.com


Layer	Responsibility	Technologies
Source	Generate business data	PostgreSQL, APIs, MongoDB
Ingestion	Collect and transfer data	NiFi, Python, Debezium, Kafka
Storage	Store raw and processed data	MinIO, HDFS, Parquet
Processing	Transform and clean data	Apache Spark, PySpark
Serving	Provide analytical data	Hive, SQL, BI

There is also a cross-cutting infrastructure layer:
- Airflow for orchestration.
- Docker for deployment.
- Prometheus and Grafana for monitoring.
- Automated testing and CI/CD for reliability.
Let's explore each layer.
3. Layer 1 — Data Sources
Your platform needs multiple independent data sources.

I recommend simulating four business systems.










A. Customer Management System

PostgreSQL

Stores customer information.

Example: customer_id, name, email, address, registration_date.













B. Policy Management System

PostgreSQL

Stores insurance policies.

Example: policy_id, customer_id, policy_type, premium, start_date, status.













C. Payment Management System

PostgreSQL

Stores financial transactions.

Example: payment_id, customer_id, policy_id, amount, payment_date, status.













D. Claims Management System

MongoDB**

      Stores insurance claim records.

      Example: claim_id, customer_id, policy_id, claim_type, claim_amount, claim_status.



Important engineering concept:

These systems should be independent.

Don't create one database containing every table just to make your project easier.

The point is to simulate the integration challenge that real Data Engineers face when collecting data from different systems.
4. Layer 2 — Data Ingestion
This is where your Data Engineering work becomes interesting.

Your platform must collect data from different systems. But there are two fundamentally different ways to collect it.
A. Batch ingestion
Batch ingestion means collecting data periodically.

For example:
- Every hour, collect new customer records.
- Every day, collect insurance policies.
- Every night, collect claims data from an external API.








dzone.com


Example workflow:
1. Python or Apache NiFi connects to the customer database.
2. It extracts customer records.
3. It validates the data.
4. It transfers the data into the Data Lake.
5. Spark processes the data later.
For this project, use:
- Python for custom ingestion logic.
- Apache NiFi for visual data flow management.
- Apache Airflow to schedule and orchestrate batch jobs.
B. Real-time ingestion
Now imagine a customer makes an insurance payment.

The company wants to see that payment reflected in its analytical platform almost immediately.

You don't want to wait until tomorrow's batch job.

This is where Kafka and CDC come in.








conduktor.io


Example workflow:
1. A customer makes a payment.
2. The Payment Management System updates its PostgreSQL database.
3. Debezium detects the database change.
4. Debezium publishes the change event to Kafka.
5. Spark Structured Streaming consumes the event.
6. Spark validates and transforms the event.
7. The processed data is stored in the Data Lake.
For example, a payment record changes from:
{
  "payment_id": 1001,
  "customer_id": 501,
  "amount": 250,
  "status": "PENDING"
}


To:
{
  "payment_id": 1001,
  "customer_id": 501,
  "amount": 250,
  "status": "COMPLETED"
}


CDC captures that change without requiring your application to repeatedly query the entire database.

Technologies to learn:
Technology	Purpose
Apache Kafka	Event streaming platform
Debezium	Database change capture
Kafka Connect	Connector framework
Spark Streaming	Process streaming events

A key engineering challenge: CDC produces inserts, updates, and deletes. Your pipeline must handle all three correctly, including duplicate events and events arriving out of order.
5. Layer 3 — Data Lake Storage
This is the centralized storage layer.

I recommend using a Data Lake architecture based on the Medallion Architecture.

It separates data into three layers: Bronze, Silver, and Gold.








linkedin.com


A. Bronze Layer — Raw Data
This is where you store the original data received from your source systems.

For example:
data-lake/
└── bronze/
    ├── customers/
    │   └── year=2026/month=12/day=11/
    ├── policies/
    ├── payments/
    └── claims/


Characteristics:
- Preserve the original source data.
- Avoid business transformations.
- Keep ingestion timestamps.
- Track source system and batch identifiers.
- Support replay and recovery.
Why is this important?

Imagine your Spark transformation contains a bug and accidentally calculates insurance premiums incorrectly.

You can return to the Bronze Layer and reprocess the original data instead of asking the source systems to send everything again.
B. Silver Layer — Cleaned Data
This layer contains cleaned, validated, and standardized data.

For example:

Original data:
Customer ID	Email	Age
101	TEST@GMAIL.COM	25
102	null	30
103	john@gmail.com	-5

After transformation:
Customer ID	Email	Age	Quality
101	test@gmail.com	25	Valid
102	null	30	Quarantined
103	john@gmail.com	-5	Quarantined

Your pipeline should:
- Standardize email formats.
- Validate required fields.
- Remove or handle duplicates.
- Validate data types.
- Handle missing values.
- Enforce business rules.
- Maintain a quarantine area for invalid records.
Don't simply delete bad records. Preserve them with rejection reasons so that issues can be investigated.
C. Gold Layer — Business-Ready Data
This is the layer consumed by business users and analytics applications.

For example:

Monthly Revenue Table
Month	Total Payments	Total Revenue
October	1,200	$120,000
November	1,450	$145,000
December	1,600	$160,000

Other Gold datasets:
- Customer 360.
- Monthly insurance revenue.
- Insurance claims analysis.
- Policy performance.
- Payment delinquency analysis.
The business team shouldn't need to understand how Kafka or Spark works. They should be able to query reliable, well-documented datasets.
D. Which storage technology should you use?
For your first implementation, I recommend:
Technology	Responsibility
MinIO	Object storage for your Data Lake
Parquet	Columnar data file format
Apache Iceberg	Table format and data management
HDFS	Learn distributed file storage separately
Hive	SQL querying and table metadata integration

One important distinction: MinIO and HDFS are alternative storage approaches for this architecture, not technologies you need to run together from day one.

I would start with MinIO because it is easier to run locally. Later, implement an HDFS deployment as a separate learning milestone to understand the Hadoop ecosystem.

Apache Iceberg is also a useful addition because it introduces table evolution, snapshots, and reliable data management.
6. Layer 4 — Distributed Data Processing
This is probably the most technically important part of the project.

You need to learn Apache Spark deeply.








deeplearningnerds.com


Imagine the insurance company has 50 million payment records.

Your normal Python script might process everything on one machine.

Spark allows you to distribute the processing across multiple executors.

Example processing workflow:
from pyspark.sql import SparkSessionfrom pyspark.sql.functions import col, sumspark = (    SparkSession.builder    .appName("InsuranceRevenuePipeline")    .getOrCreate())payments = spark.read.parquet(    "s3a://data-lake/bronze/payments/")valid_payments = payments.filter(    (col("status") == "COMPLETED") &    (col("amount") > 0))monthly_revenue = (    valid_payments    .groupBy("payment_month")    .agg(sum("amount").alias("total_revenue")))monthly_revenue.write.mode("overwrite").parquet(    "s3a://data-lake/gold/monthly_revenue/")



This is a simplified example, but it introduces an actual Spark transformation.

Your learning objectives should include:
1. Spark architecture: Driver, Executors, Cluster Manager.
2. DataFrames and Spark SQL.
3. Lazy evaluation.
4. Transformations and actions.
5. Narrow vs wide transformations.
6. Shuffling and partitioning.
7. Caching and persistence.
8. Join optimization.
9. Broadcast joins.
10. Fault tolerance and execution plans.
A particularly important exercise:

Process the same dataset using regular Python/Pandas and PySpark. Compare execution time, memory usage, and scaling behavior as the dataset grows.

Don't assume Spark is automatically faster. For small datasets, Spark's overhead can make it slower. Learn when distributed processing is actually justified.
7. Layer 5 — Data Serving and Analytics
Now your data is stored and processed. How can the business actually use it?

You need a serving layer.








hadoopclusterrensada.blogspot.com


For example, an analyst should be able to execute:
SELECT
    payment_month,
    SUM(total_revenue) AS revenue
FROM gold.monthly_revenue
GROUP BY payment_month
ORDER BY payment_month;


You can expose Gold datasets through:
- Apache Hive for SQL querying.
- Trino as an additional distributed SQL query engine.
- Superset or Power BI for dashboards.
The important principle is that your Data Lake should not just store data. It should make trustworthy data accessible to other systems and business users.
8. Layer 6 — Orchestration and Platform Operations
This is what separates a simple Data Engineering tutorial from a more realistic enterprise platform.

You need to manage the entire lifecycle of your pipelines.
A. Airflow — Pipeline orchestration
Imagine your daily processing workflow:
#chatgpt-mermaid-_r_2b6_{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;fill:rgb(237, 237, 237);}@keyframes edge-animation-frame{from{stroke-dashoffset:0;}}@keyframes dash{to{stroke-dashoffset:0;}}#chatgpt-mermaid-_r_2b6_ .edge-animation-slow{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 50s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-_r_2b6_ .edge-animation-fast{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 20s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-_r_2b6_ .error-icon{fill:rgb(48, 48, 48);}#chatgpt-mermaid-_r_2b6_ .error-text{fill:rgb(237, 237, 237);stroke:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2b6_ .edge-thickness-normal{stroke-width:1px;}#chatgpt-mermaid-_r_2b6_ .edge-thickness-thick{stroke-width:3.5px;}#chatgpt-mermaid-_r_2b6_ .edge-pattern-solid{stroke-dasharray:0;}#chatgpt-mermaid-_r_2b6_ .edge-thickness-invisible{stroke-width:0;fill:none;}#chatgpt-mermaid-_r_2b6_ .edge-pattern-dashed{stroke-dasharray:3;}#chatgpt-mermaid-_r_2b6_ .edge-pattern-dotted{stroke-dasharray:2;}#chatgpt-mermaid-_r_2b6_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2b6_ .marker.cross{stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2b6_ svg{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;}#chatgpt-mermaid-_r_2b6_ p{margin:0;}#chatgpt-mermaid-_r_2b6_ .label{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2b6_ .cluster-label text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2b6_ .cluster-label span{color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2b6_ .cluster-label span p{background-color:transparent;}#chatgpt-mermaid-_r_2b6_ .label text,#chatgpt-mermaid-_r_2b6_ span{fill:rgb(237, 237, 237);color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2b6_ .node rect,#chatgpt-mermaid-_r_2b6_ .node circle,#chatgpt-mermaid-_r_2b6_ .node ellipse,#chatgpt-mermaid-_r_2b6_ .node polygon,#chatgpt-mermaid-_r_2b6_ .node path{fill:rgb(9, 23, 44);stroke:rgb(31, 78, 148);stroke-width:1px;}#chatgpt-mermaid-_r_2b6_ .rough-node .label text,#chatgpt-mermaid-_r_2b6_ .node .label text,#chatgpt-mermaid-_r_2b6_ .image-shape .label,#chatgpt-mermaid-_r_2b6_ .icon-shape .label{text-anchor:middle;}#chatgpt-mermaid-_r_2b6_ .node .katex path{fill:#000;stroke:#000;stroke-width:1px;}#chatgpt-mermaid-_r_2b6_ .rough-node .label,#chatgpt-mermaid-_r_2b6_ .node .label,#chatgpt-mermaid-_r_2b6_ .image-shape .label,#chatgpt-mermaid-_r_2b6_ .icon-shape .label{text-align:center;}#chatgpt-mermaid-_r_2b6_ .node.clickable{cursor:pointer;}#chatgpt-mermaid-_r_2b6_ .root .anchor path{fill:rgb(175, 175, 175)!important;stroke-width:0;stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2b6_ .arrowheadPath{fill:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2b6_ .edgePath .path{stroke:rgb(175, 175, 175);stroke-width:1px;}#chatgpt-mermaid-_r_2b6_ .flowchart-link{stroke:rgb(175, 175, 175);fill:none;}#chatgpt-mermaid-_r_2b6_ .edgeLabel{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-_r_2b6_ .edgeLabel p{background-color:rgb(0, 0, 0);}#chatgpt-mermaid-_r_2b6_ .edgeLabel rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-_r_2b6_ .labelBkg{background-color:rgba(0, 0, 0, 0.5);}#chatgpt-mermaid-_r_2b6_ .cluster rect{fill:rgb(48, 48, 48);stroke:rgba(255, 255, 255, 0.15);stroke-width:1px;}#chatgpt-mermaid-_r_2b6_ .cluster text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2b6_ .cluster span{color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2b6_ div.mermaidTooltip{position:absolute;text-align:center;max-width:200px;padding:2px;font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:12px;background:rgb(48, 48, 48);border:1px solid rgba(255, 255, 255, 0.15);border-radius:2px;pointer-events:none;z-index:100;}#chatgpt-mermaid-_r_2b6_ .flowchartTitleText{text-anchor:middle;font-size:18px;fill:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2b6_ rect.text{fill:none;stroke-width:0;}#chatgpt-mermaid-_r_2b6_ .icon-shape,#chatgpt-mermaid-_r_2b6_ .image-shape{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-_r_2b6_ .icon-shape p,#chatgpt-mermaid-_r_2b6_ .image-shape p{background-color:rgb(0, 0, 0);padding:2px;}#chatgpt-mermaid-_r_2b6_ .icon-shape .label rect,#chatgpt-mermaid-_r_2b6_ .image-shape .label rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-_r_2b6_ .label-icon{display:inline-block;height:1em;overflow:visible;vertical-align:-0.125em;}#chatgpt-mermaid-_r_2b6_ .node .label-icon path{fill:currentColor;stroke:revert;stroke-width:revert;}#chatgpt-mermaid-_r_2b6_ .node .neo-node{stroke:rgb(31, 78, 148);}#chatgpt-mermaid-_r_2b6_ [data-look="neo"].node rect,#chatgpt-mermaid-_r_2b6_ [data-look="neo"].cluster rect,#chatgpt-mermaid-_r_2b6_ [data-look="neo"].node polygon{stroke:url(#chatgpt-mermaid-_r_2b6_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2b6_ [data-look="neo"].swimlane.cluster rect{filter:none;}#chatgpt-mermaid-_r_2b6_ [data-look="neo"].node path{stroke:url(#chatgpt-mermaid-_r_2b6_-gradient);stroke-width:1px;}#chatgpt-mermaid-_r_2b6_ [data-look="neo"].node .outer-path{filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2b6_ [data-look="neo"].node .neo-line path{stroke:rgb(31, 78, 148);filter:none;}#chatgpt-mermaid-_r_2b6_ [data-look="neo"].node circle{stroke:url(#chatgpt-mermaid-_r_2b6_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2b6_ [data-look="neo"].node circle .state-start{fill:#000000;}#chatgpt-mermaid-_r_2b6_ [data-look="neo"].icon-shape .icon{fill:url(#chatgpt-mermaid-_r_2b6_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2b6_ [data-look="neo"].icon-shape .icon-neo path{stroke:url(#chatgpt-mermaid-_r_2b6_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2b6_ .node text{font-size:14px;font-weight:600;letter-spacing:normal;fill:rgb(153, 206, 255);}#chatgpt-mermaid-_r_2b6_ .edgeLabels text{font-size:13px;font-weight:600;letter-spacing:-0.08px;fill:rgb(153, 206, 255);}#chatgpt-mermaid-_r_2b6_ .node tspan[font-weight="normal"],#chatgpt-mermaid-_r_2b6_ .edgeLabels tspan[font-weight="normal"]{font-weight:600;}#chatgpt-mermaid-_r_2b6_ .edgeLabel .label rect{opacity:1;rx:13px;ry:13px;fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-width:1px;}#chatgpt-mermaid-_r_2b6_ .node rect,#chatgpt-mermaid-_r_2b6_ .node circle,#chatgpt-mermaid-_r_2b6_ .node ellipse,#chatgpt-mermaid-_r_2b6_ .node polygon,#chatgpt-mermaid-_r_2b6_ .node path{fill:rgb(0, 40, 77);stroke:rgba(255, 255, 255, 0.1);stroke-width:1px;}#chatgpt-mermaid-_r_2b6_ .node rect{rx:16px;ry:16px;}#chatgpt-mermaid-_r_2b6_ .mermaid-decision .label-container{fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-dasharray:2,2;}#chatgpt-mermaid-_r_2b6_ .edgePaths .flowchart-link{stroke:rgb(175, 175, 175);stroke-width:1px;stroke-linecap:round;stroke-linejoin:round;}#chatgpt-mermaid-_r_2b6_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2b6_ :root{--mermaid-font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";}Start Daily PipelineExtract Customer DataExtract Policy DataExtract Claims DataValidate Raw DataRun Spark TransformationsGenerate Gold TablesRun Data Quality TestsPublish Analytics TablesPipeline Complete





Airflow controls when tasks run, what depends on what, and what happens when tasks fail.

For example:
- If customer extraction fails, don't run dependent transformations.
- Retry transient database errors.
- Alert when a pipeline exceeds its expected duration.
- Support rerunning failed tasks.
B. Monitoring — Prometheus and Grafana
You should monitor more than whether a pipeline succeeded.

Track:
Metric	Why it matters
Pipeline duration	Detect slow jobs
Records ingested	Detect missing data
Processing throughput	Understand performance
Failed records	Monitor data quality
Kafka consumer lag	Detect streaming delays
Spark executor failures	Detect processing problems
Storage utilization	Prevent capacity issues









db-blog.web.cern.ch


For example, if Kafka consumer lag suddenly increases, your monitoring system should alert you that the streaming pipeline is falling behind.
C. Production reliability
Implement these scenarios:
- Database temporarily unavailable.
- Kafka broker unavailable.
- Spark job crashes.
- Duplicate messages.
- Malformed data.
- Storage capacity issues.
- Schema changes in source systems.
Your platform should recover safely instead of silently losing data.

This is particularly relevant to the company's responsibilities around platform stability, incidents, updates, patches, and performance tuning.
9. Complete system architecture
Now let's combine everything into one architecture.

This is the architecture I would eventually aim to implement.
#chatgpt-mermaid-_r_2ba_{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;fill:rgb(237, 237, 237);}@keyframes edge-animation-frame{from{stroke-dashoffset:0;}}@keyframes dash{to{stroke-dashoffset:0;}}#chatgpt-mermaid-_r_2ba_ .edge-animation-slow{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 50s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-_r_2ba_ .edge-animation-fast{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 20s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-_r_2ba_ .error-icon{fill:rgb(48, 48, 48);}#chatgpt-mermaid-_r_2ba_ .error-text{fill:rgb(237, 237, 237);stroke:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2ba_ .edge-thickness-normal{stroke-width:1px;}#chatgpt-mermaid-_r_2ba_ .edge-thickness-thick{stroke-width:3.5px;}#chatgpt-mermaid-_r_2ba_ .edge-pattern-solid{stroke-dasharray:0;}#chatgpt-mermaid-_r_2ba_ .edge-thickness-invisible{stroke-width:0;fill:none;}#chatgpt-mermaid-_r_2ba_ .edge-pattern-dashed{stroke-dasharray:3;}#chatgpt-mermaid-_r_2ba_ .edge-pattern-dotted{stroke-dasharray:2;}#chatgpt-mermaid-_r_2ba_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2ba_ .marker.cross{stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2ba_ svg{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;}#chatgpt-mermaid-_r_2ba_ p{margin:0;}#chatgpt-mermaid-_r_2ba_ .label{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2ba_ .cluster-label text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2ba_ .cluster-label span{color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2ba_ .cluster-label span p{background-color:transparent;}#chatgpt-mermaid-_r_2ba_ .label text,#chatgpt-mermaid-_r_2ba_ span{fill:rgb(237, 237, 237);color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2ba_ .node rect,#chatgpt-mermaid-_r_2ba_ .node circle,#chatgpt-mermaid-_r_2ba_ .node ellipse,#chatgpt-mermaid-_r_2ba_ .node polygon,#chatgpt-mermaid-_r_2ba_ .node path{fill:rgb(9, 23, 44);stroke:rgb(31, 78, 148);stroke-width:1px;}#chatgpt-mermaid-_r_2ba_ .rough-node .label text,#chatgpt-mermaid-_r_2ba_ .node .label text,#chatgpt-mermaid-_r_2ba_ .image-shape .label,#chatgpt-mermaid-_r_2ba_ .icon-shape .label{text-anchor:middle;}#chatgpt-mermaid-_r_2ba_ .node .katex path{fill:#000;stroke:#000;stroke-width:1px;}#chatgpt-mermaid-_r_2ba_ .rough-node .label,#chatgpt-mermaid-_r_2ba_ .node .label,#chatgpt-mermaid-_r_2ba_ .image-shape .label,#chatgpt-mermaid-_r_2ba_ .icon-shape .label{text-align:center;}#chatgpt-mermaid-_r_2ba_ .node.clickable{cursor:pointer;}#chatgpt-mermaid-_r_2ba_ .root .anchor path{fill:rgb(175, 175, 175)!important;stroke-width:0;stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2ba_ .arrowheadPath{fill:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2ba_ .edgePath .path{stroke:rgb(175, 175, 175);stroke-width:1px;}#chatgpt-mermaid-_r_2ba_ .flowchart-link{stroke:rgb(175, 175, 175);fill:none;}#chatgpt-mermaid-_r_2ba_ .edgeLabel{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-_r_2ba_ .edgeLabel p{background-color:rgb(0, 0, 0);}#chatgpt-mermaid-_r_2ba_ .edgeLabel rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-_r_2ba_ .labelBkg{background-color:rgba(0, 0, 0, 0.5);}#chatgpt-mermaid-_r_2ba_ .cluster rect{fill:rgb(48, 48, 48);stroke:rgba(255, 255, 255, 0.15);stroke-width:1px;}#chatgpt-mermaid-_r_2ba_ .cluster text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2ba_ .cluster span{color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2ba_ div.mermaidTooltip{position:absolute;text-align:center;max-width:200px;padding:2px;font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:12px;background:rgb(48, 48, 48);border:1px solid rgba(255, 255, 255, 0.15);border-radius:2px;pointer-events:none;z-index:100;}#chatgpt-mermaid-_r_2ba_ .flowchartTitleText{text-anchor:middle;font-size:18px;fill:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2ba_ rect.text{fill:none;stroke-width:0;}#chatgpt-mermaid-_r_2ba_ .icon-shape,#chatgpt-mermaid-_r_2ba_ .image-shape{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-_r_2ba_ .icon-shape p,#chatgpt-mermaid-_r_2ba_ .image-shape p{background-color:rgb(0, 0, 0);padding:2px;}#chatgpt-mermaid-_r_2ba_ .icon-shape .label rect,#chatgpt-mermaid-_r_2ba_ .image-shape .label rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-_r_2ba_ .label-icon{display:inline-block;height:1em;overflow:visible;vertical-align:-0.125em;}#chatgpt-mermaid-_r_2ba_ .node .label-icon path{fill:currentColor;stroke:revert;stroke-width:revert;}#chatgpt-mermaid-_r_2ba_ .node .neo-node{stroke:rgb(31, 78, 148);}#chatgpt-mermaid-_r_2ba_ [data-look="neo"].node rect,#chatgpt-mermaid-_r_2ba_ [data-look="neo"].cluster rect,#chatgpt-mermaid-_r_2ba_ [data-look="neo"].node polygon{stroke:url(#chatgpt-mermaid-_r_2ba_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2ba_ [data-look="neo"].swimlane.cluster rect{filter:none;}#chatgpt-mermaid-_r_2ba_ [data-look="neo"].node path{stroke:url(#chatgpt-mermaid-_r_2ba_-gradient);stroke-width:1px;}#chatgpt-mermaid-_r_2ba_ [data-look="neo"].node .outer-path{filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2ba_ [data-look="neo"].node .neo-line path{stroke:rgb(31, 78, 148);filter:none;}#chatgpt-mermaid-_r_2ba_ [data-look="neo"].node circle{stroke:url(#chatgpt-mermaid-_r_2ba_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2ba_ [data-look="neo"].node circle .state-start{fill:#000000;}#chatgpt-mermaid-_r_2ba_ [data-look="neo"].icon-shape .icon{fill:url(#chatgpt-mermaid-_r_2ba_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2ba_ [data-look="neo"].icon-shape .icon-neo path{stroke:url(#chatgpt-mermaid-_r_2ba_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2ba_ .node text{font-size:14px;font-weight:600;letter-spacing:normal;fill:rgb(153, 206, 255);}#chatgpt-mermaid-_r_2ba_ .edgeLabels text{font-size:13px;font-weight:600;letter-spacing:-0.08px;fill:rgb(153, 206, 255);}#chatgpt-mermaid-_r_2ba_ .node tspan[font-weight="normal"],#chatgpt-mermaid-_r_2ba_ .edgeLabels tspan[font-weight="normal"]{font-weight:600;}#chatgpt-mermaid-_r_2ba_ .edgeLabel .label rect{opacity:1;rx:13px;ry:13px;fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-width:1px;}#chatgpt-mermaid-_r_2ba_ .node rect,#chatgpt-mermaid-_r_2ba_ .node circle,#chatgpt-mermaid-_r_2ba_ .node ellipse,#chatgpt-mermaid-_r_2ba_ .node polygon,#chatgpt-mermaid-_r_2ba_ .node path{fill:rgb(0, 40, 77);stroke:rgba(255, 255, 255, 0.1);stroke-width:1px;}#chatgpt-mermaid-_r_2ba_ .node rect{rx:16px;ry:16px;}#chatgpt-mermaid-_r_2ba_ .mermaid-decision .label-container{fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-dasharray:2,2;}#chatgpt-mermaid-_r_2ba_ .edgePaths .flowchart-link{stroke:rgb(175, 175, 175);stroke-width:1px;stroke-linecap:round;stroke-linejoin:round;}#chatgpt-mermaid-_r_2ba_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2ba_ :root{--mermaid-font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";}7. Platform Operations6. Data Serving5. Orchestration4. Data Processing3. Enterprise Data Lake2. Data Ingestion1. Business Data SourcesPrometheusGrafanaLogs / AlertsApache Hive / TrinoBI Dashboard / AnalyticsApache AirflowApache Spark BatchSpark Structured StreamingBronze - Raw DataSilver - Clean DataGold - Business DataApache NiFi / PythonDebezium CDCApache KafkaCustomer PostgreSQLPolicy PostgreSQLPayment PostgreSQLClaims MongoDBExternal APIs





Conceptual target architecture. The initial implementation should introduce these components incrementally.

There is an important architectural decision here: the batch and streaming paths can both write to the Bronze Layer, but you must define consistent schemas, event identifiers, and processing rules so they don't create conflicting records.
10. How the project maps to the company's job description
This is one of the most important reasons I recommend this project.
Company requirement	Your project implementation
Integrate Big Data tools	Integrate Spark, Kafka, Hadoop, NiFi
Implement ETL/ELT	Build batch and streaming pipelines
Performance tuning	Optimize Spark jobs and queries
Enterprise Data Lake	Bronze, Silver, Gold architecture
POC on integration patterns	Compare NiFi, Python, and CDC approaches
Platform stability	Failure recovery and monitoring
Incidents and change requests	Simulate operational incidents
Technical documentation	Architecture diagrams and runbooks
Unit and integration tests	Test ingestion and transformation
Updates and patches	Maintain container and service versions
Support business users	Provide documented Gold datasets
Agile delivery	Build incremental milestones

You can use this table as your project acceptance checklist.
11. Recommended development roadmap
I wouldn't attempt to implement the complete architecture immediately.

Build it in releases, just like you approached your microservices project.
Enterprise Data Lake — Development milestones
Suggested implementation order, not a rigid calendar.
1. Milestone 1 — Foundation
   - Set up repository and development environment.
   - Create independent source databases.
   - Generate realistic business data.
   - Build initial Python ingestion.
   - Store raw data in MinIO.
   Deliverable: Working ingestion pipeline
2. Milestone 2 — Data Lake Architecture
   - Implement Bronze, Silver, Gold.
   - Introduce Parquet.
   - Build data validation.
   - Implement data partitioning.
   - Add Apache Iceberg.
   Deliverable: Structured Data Lake
3. Milestone 3 — Distributed Processing
   - Deploy Spark.
   - Build PySpark transformations.
   - Implement analytical aggregations.
   - Learn Spark performance optimization.
   - Integrate Hive or Trino.
   Deliverable: Distributed processing engine
4. Milestone 4 — Streaming and CDC
   - Deploy Kafka.
   - Integrate Debezium.
   - Capture PostgreSQL changes.
   - Process events with Spark Streaming.
   - Handle duplicate and late events.
   Deliverable: Real-time ingestion pipeline
5. Milestone 5 — Orchestration
   - Integrate Airflow.
   - Schedule batch jobs.
   - Implement dependencies and retries.
   - Add backfill and recovery procedures.
   Deliverable: Automated data platform
6. Milestone 6 — Enterprise Operations
   - Implement monitoring and alerting.
   - Build unit and integration tests.
   - Add structured logging.
   - Implement CI/CD.
   - Test failures and recovery.
   Deliverable: Production-style platform
7. Milestone 7 — Hadoop and Cloud
   - Deploy HDFS and YARN.
   - Understand Hadoop cluster management.
   - Integrate Hive.
   - Deploy selected components to Azure.
   - Document infrastructure and operational procedures.
   Deliverable: Cloud and Hadoop deployment

12. Repository structure
I recommend using a monorepo because this project contains multiple interconnected services.

Here is a possible structure:
enterprise-data-lake/
│
├── infrastructure/
│   ├── docker/
│   ├── kafka/
│   ├── spark/
│   ├── airflow/
│   ├── minio/
│   └── monitoring/
│
├── ingestion/
│   ├── python/
│   ├── nifi/
│   └── debezium/
│
├── processing/
│   ├── batch/
│   ├── streaming/
│   └── common/
│
├── storage/
│   ├── bronze/
│   ├── silver/
│   └── gold/
│
├── orchestration/
│   └── dags/
│
├── data-quality/
│
├── serving/
│   ├── hive/
│   └── analytics/
│
├── tests/
│   ├── unit/
│   ├── integration/
│   └── end-to-end/
│
├── monitoring/
│
├── docs/
│   ├── architecture/
│   ├── data-dictionary/
│   ├── runbooks/
│   └── decisions/
│
├── scripts/
│
├── docker-compose.yml
└── README.md


You don't have to create every directory at the beginning. Introduce them when their corresponding components become necessary.
13. What makes this project genuinely impressive?
I want you to go beyond simply making all the services communicate.

A real Data Engineer needs to prove that the platform is reliable, scalable, and correct.

Here are the engineering challenges I want you to solve.
Challenge	What you should demonstrate
Scalability	Process millions of records
Reliability	Recover from failed jobs
Idempotency	Reprocessing doesn't duplicate data
Data consistency	Updates and deletes are handled correctly
Schema evolution	Handle new or changed source fields
Performance	Optimize Spark execution
Data quality	Detect invalid and missing records
Observability	Identify failures and bottlenecks
Security	Manage credentials and access permissions
Maintainability	Versioned configurations and documentation

I would also establish measurable acceptance criteria.

For example:
- Reprocessing the same batch does not create duplicate records.
- Every rejected record has a recorded reason.
- A failed pipeline can resume or safely rerun.
- CDC updates correctly reflect in the analytical tables.
- Pipeline latency and processing throughput are measurable.
- Spark performance is benchmarked at different dataset sizes.
- Automated tests validate critical transformations.
Don't claim a system supports millions of records just because you generated millions of rows. Actually benchmark it and document the hardware, configuration, dataset size, and results.
14. My recommended technology stack
There are many tools here, so I want to distinguish the core stack from technologies you should add later.
Phase 1 — Core stack










Python

Programming











PySpark

Processing











Kafka

Streaming











MinIO

Storage











Airflow

Orchestration











Docker

Infrastructure



Phase 2 — Enterprise ecosystem
- Hadoop (HDFS + YARN)
- Hive
- NiFi
- Debezium
- Iceberg
- Trino
- Prometheus + Grafana
  
  Phase 3 — Cloud
- Microsoft Azure
- Azure Data Lake Storage
- Azure Databricks
- Azure monitoring and identity services

One recommendation: don't try to deploy Spark, Hadoop, Kafka, NiFi, Airflow, and Kubernetes simultaneously on your laptop. Your current computer has 16 GB RAM, so start with a lightweight Docker environment and a small number of services. Add components progressively, and use cloud resources or a larger environment when you reach cluster-scale experiments.
15. Learning resources
These are the official resources I would use throughout the project.
Subject	Resource
Data Engineering concepts	Data Engineering Zoomcamp
Apache Spark	Spark Documentation
Hadoop	Hadoop Documentation
Kafka	Kafka Documentation
Debezium	Debezium Documentation
Airflow	Airflow Documentation
Apache NiFi	NiFi Documentation
Apache Iceberg	Iceberg Documentation
Azure	Microsoft Learn


16. My final recommendation: How I want you to approach this
There is something important I want to emphasize.

You have already built microservices projects, studied cloud computing, and explored distributed systems. This project should build upon those experiences rather than repeat them.

I would approach it using three rules:

Rule 1 — Learn before implementing.

Before asking an AI coding agent to implement Spark, understand Spark's architecture, execution model, and purpose.

Rule 2 — Use AI as an engineering assistant.

You can absolutely use Claude Code, Codex, or Gemini to help implement infrastructure, write tests, review architecture, and troubleshoot errors.

But you should be able to explain:
- Why did you choose this technology?
- What problem does it solve?
- What happens when it fails?
- How would you optimize it?
- What alternatives did you consider?
Rule 3 — Every milestone must produce something measurable.

Don't consider a milestone complete simply because the code runs. It should have tests, documentation, evidence, and acceptance criteria.

My suggested allocation for the project is approximately:
- 30% learning concepts and architecture.
- 50% implementation and experimentation.
- 20% testing, troubleshooting, and documentation.
The objective is to become an engineer who can independently understand and operate the platform, not just someone who can generate it with AI.

One last thing: I would make this your flagship portfolio project for the next year. You don't need multiple disconnected Data Engineering projects if you can demonstrate serious engineering depth in one evolving platform.

The next logical step is to turn this architecture into a formal technical specification: system requirements, component responsibilities, data contracts, architecture decisions, milestone acceptance criteria, and implementation tasks. That will give you a proper engineering blueprint before you start coding.

Think of it as a real company's internal Data Platform, not just a Python application or a dashboard.

When you open your Enterprise Data Lake Platform, I imagine seeing two main things:
1. The engineering infrastructure — databases, Kafka, Spark, Airflow, storage, and processing pipelines.
2. The Data Platform Dashboard — a web interface where engineers monitor pipelines, inspect data, track failures, and manage the platform.
Here is how I envision it.
1. Overall appearance








bilytica.com


The dashboard would have a navigation sidebar:
- Overview
- Data Sources
- Ingestion Pipelines
- Data Lake
- Processing Jobs
- Streaming
- Data Quality
- Monitoring
- Query Explorer
- Infrastructure
This is an operational interface for engineers, not necessarily an interface for ordinary business customers.
2. Main dashboard








mpowerup.cloud


When you enter the dashboard, you should see:
Metric	Example
Connected data sources	4
Active pipelines	12
Records processed today	2.5M
Successful jobs	98
Failed jobs	2
Kafka consumer lag	120 events

Below that, show:
- Pipeline execution history.
- Data ingestion volume over time.
- Processing performance.
- Failed pipeline alerts.
- Storage utilization.
These should be real metrics collected from your infrastructure, not hardcoded dashboard numbers.
3. Data Pipeline Visualization








edwardvaneechoud.github.io


This is one of the most important interfaces.

You should be able to see how data moves through the platform:
#chatgpt-mermaid-_r_2hk_{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;fill:rgb(237, 237, 237);}@keyframes edge-animation-frame{from{stroke-dashoffset:0;}}@keyframes dash{to{stroke-dashoffset:0;}}#chatgpt-mermaid-_r_2hk_ .edge-animation-slow{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 50s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-_r_2hk_ .edge-animation-fast{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 20s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-_r_2hk_ .error-icon{fill:rgb(48, 48, 48);}#chatgpt-mermaid-_r_2hk_ .error-text{fill:rgb(237, 237, 237);stroke:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2hk_ .edge-thickness-normal{stroke-width:1px;}#chatgpt-mermaid-_r_2hk_ .edge-thickness-thick{stroke-width:3.5px;}#chatgpt-mermaid-_r_2hk_ .edge-pattern-solid{stroke-dasharray:0;}#chatgpt-mermaid-_r_2hk_ .edge-thickness-invisible{stroke-width:0;fill:none;}#chatgpt-mermaid-_r_2hk_ .edge-pattern-dashed{stroke-dasharray:3;}#chatgpt-mermaid-_r_2hk_ .edge-pattern-dotted{stroke-dasharray:2;}#chatgpt-mermaid-_r_2hk_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2hk_ .marker.cross{stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2hk_ svg{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;}#chatgpt-mermaid-_r_2hk_ p{margin:0;}#chatgpt-mermaid-_r_2hk_ .label{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2hk_ .cluster-label text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2hk_ .cluster-label span{color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2hk_ .cluster-label span p{background-color:transparent;}#chatgpt-mermaid-_r_2hk_ .label text,#chatgpt-mermaid-_r_2hk_ span{fill:rgb(237, 237, 237);color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2hk_ .node rect,#chatgpt-mermaid-_r_2hk_ .node circle,#chatgpt-mermaid-_r_2hk_ .node ellipse,#chatgpt-mermaid-_r_2hk_ .node polygon,#chatgpt-mermaid-_r_2hk_ .node path{fill:rgb(9, 23, 44);stroke:rgb(31, 78, 148);stroke-width:1px;}#chatgpt-mermaid-_r_2hk_ .rough-node .label text,#chatgpt-mermaid-_r_2hk_ .node .label text,#chatgpt-mermaid-_r_2hk_ .image-shape .label,#chatgpt-mermaid-_r_2hk_ .icon-shape .label{text-anchor:middle;}#chatgpt-mermaid-_r_2hk_ .node .katex path{fill:#000;stroke:#000;stroke-width:1px;}#chatgpt-mermaid-_r_2hk_ .rough-node .label,#chatgpt-mermaid-_r_2hk_ .node .label,#chatgpt-mermaid-_r_2hk_ .image-shape .label,#chatgpt-mermaid-_r_2hk_ .icon-shape .label{text-align:center;}#chatgpt-mermaid-_r_2hk_ .node.clickable{cursor:pointer;}#chatgpt-mermaid-_r_2hk_ .root .anchor path{fill:rgb(175, 175, 175)!important;stroke-width:0;stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2hk_ .arrowheadPath{fill:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2hk_ .edgePath .path{stroke:rgb(175, 175, 175);stroke-width:1px;}#chatgpt-mermaid-_r_2hk_ .flowchart-link{stroke:rgb(175, 175, 175);fill:none;}#chatgpt-mermaid-_r_2hk_ .edgeLabel{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-_r_2hk_ .edgeLabel p{background-color:rgb(0, 0, 0);}#chatgpt-mermaid-_r_2hk_ .edgeLabel rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-_r_2hk_ .labelBkg{background-color:rgba(0, 0, 0, 0.5);}#chatgpt-mermaid-_r_2hk_ .cluster rect{fill:rgb(48, 48, 48);stroke:rgba(255, 255, 255, 0.15);stroke-width:1px;}#chatgpt-mermaid-_r_2hk_ .cluster text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2hk_ .cluster span{color:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2hk_ div.mermaidTooltip{position:absolute;text-align:center;max-width:200px;padding:2px;font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:12px;background:rgb(48, 48, 48);border:1px solid rgba(255, 255, 255, 0.15);border-radius:2px;pointer-events:none;z-index:100;}#chatgpt-mermaid-_r_2hk_ .flowchartTitleText{text-anchor:middle;font-size:18px;fill:rgb(237, 237, 237);}#chatgpt-mermaid-_r_2hk_ rect.text{fill:none;stroke-width:0;}#chatgpt-mermaid-_r_2hk_ .icon-shape,#chatgpt-mermaid-_r_2hk_ .image-shape{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-_r_2hk_ .icon-shape p,#chatgpt-mermaid-_r_2hk_ .image-shape p{background-color:rgb(0, 0, 0);padding:2px;}#chatgpt-mermaid-_r_2hk_ .icon-shape .label rect,#chatgpt-mermaid-_r_2hk_ .image-shape .label rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-_r_2hk_ .label-icon{display:inline-block;height:1em;overflow:visible;vertical-align:-0.125em;}#chatgpt-mermaid-_r_2hk_ .node .label-icon path{fill:currentColor;stroke:revert;stroke-width:revert;}#chatgpt-mermaid-_r_2hk_ .node .neo-node{stroke:rgb(31, 78, 148);}#chatgpt-mermaid-_r_2hk_ [data-look="neo"].node rect,#chatgpt-mermaid-_r_2hk_ [data-look="neo"].cluster rect,#chatgpt-mermaid-_r_2hk_ [data-look="neo"].node polygon{stroke:url(#chatgpt-mermaid-_r_2hk_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2hk_ [data-look="neo"].swimlane.cluster rect{filter:none;}#chatgpt-mermaid-_r_2hk_ [data-look="neo"].node path{stroke:url(#chatgpt-mermaid-_r_2hk_-gradient);stroke-width:1px;}#chatgpt-mermaid-_r_2hk_ [data-look="neo"].node .outer-path{filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2hk_ [data-look="neo"].node .neo-line path{stroke:rgb(31, 78, 148);filter:none;}#chatgpt-mermaid-_r_2hk_ [data-look="neo"].node circle{stroke:url(#chatgpt-mermaid-_r_2hk_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2hk_ [data-look="neo"].node circle .state-start{fill:#000000;}#chatgpt-mermaid-_r_2hk_ [data-look="neo"].icon-shape .icon{fill:url(#chatgpt-mermaid-_r_2hk_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2hk_ [data-look="neo"].icon-shape .icon-neo path{stroke:url(#chatgpt-mermaid-_r_2hk_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-_r_2hk_ .node text{font-size:14px;font-weight:600;letter-spacing:normal;fill:rgb(153, 206, 255);}#chatgpt-mermaid-_r_2hk_ .edgeLabels text{font-size:13px;font-weight:600;letter-spacing:-0.08px;fill:rgb(153, 206, 255);}#chatgpt-mermaid-_r_2hk_ .node tspan[font-weight="normal"],#chatgpt-mermaid-_r_2hk_ .edgeLabels tspan[font-weight="normal"]{font-weight:600;}#chatgpt-mermaid-_r_2hk_ .edgeLabel .label rect{opacity:1;rx:13px;ry:13px;fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-width:1px;}#chatgpt-mermaid-_r_2hk_ .node rect,#chatgpt-mermaid-_r_2hk_ .node circle,#chatgpt-mermaid-_r_2hk_ .node ellipse,#chatgpt-mermaid-_r_2hk_ .node polygon,#chatgpt-mermaid-_r_2hk_ .node path{fill:rgb(0, 40, 77);stroke:rgba(255, 255, 255, 0.1);stroke-width:1px;}#chatgpt-mermaid-_r_2hk_ .node rect{rx:16px;ry:16px;}#chatgpt-mermaid-_r_2hk_ .mermaid-decision .label-container{fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-dasharray:2,2;}#chatgpt-mermaid-_r_2hk_ .edgePaths .flowchart-link{stroke:rgb(175, 175, 175);stroke-width:1px;stroke-linecap:round;stroke-linejoin:round;}#chatgpt-mermaid-_r_2hk_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-_r_2hk_ :root{--mermaid-font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";}PostgreSQLCDC / DebeziumKafkaSparkBronzeSilverGoldAnalytics





Clicking a component should show its details.

For example, clicking Kafka could show:
- Topic names.
- Number of messages.
- Consumer groups.
- Consumer lag.
- Throughput.
- Connection status.
4. Data Lake Explorer








docs.fused.io


Imagine browsing your storage:
Enterprise Data Lake
│
├── Bronze
│   ├── customers
│   ├── policies
│   ├── payments
│   └── claims
│
├── Silver
│   ├── customers_cleaned
│   ├── policies_validated
│   └── payments_cleaned
│
└── Gold
    ├── customer_360
    ├── monthly_revenue
    ├── claims_analytics
    └── policy_performance


You could inspect:
- File formats.
- Data size.
- Number of records.
- Partition information.
- Schema.
- Last updated time.
5. Processing Jobs








spark.apache.org


This section shows your Spark jobs.

For example:
Job	Status	Duration
Customer Transformation	Success	32 sec
Payment Aggregation	Success	48 sec
Claims Processing	Running	—
Policy Validation	Failed	12 sec

You should also be able to inspect logs, execution stages, task failures, and resource utilization.
6. Data Quality








collibra.com


This section answers an important question:

Can the business trust the data?

For example:
- 99.2% valid records.
- 0.5% duplicate records.
- 0.3% missing required fields.
- 150 rejected records.
You can inspect individual validation rules and why records were rejected.
7. How the complete platform fits together








medium.com


I would divide the final product into three parts:
Part 1
Data Infrastructure

The actual backend systems: Kafka, Spark, Hadoop, MinIO, Airflow, NiFi, and databases.


Part 2
Data Engineering Platform

The pipelines, transformations, storage management, orchestration, and data quality processes.


Part 3
Management Dashboard

The web interface for engineers to monitor, inspect, manage, and troubleshoot the platform.


My recommendation for your implementation
Since your primary objective is getting hired as a Data Engineer, I would allocate development effort approximately like this:
- 70%: Actual data infrastructure and engineering.
- 20%: Monitoring, reliability, and operational tooling.
- 10%: Dashboard and user interface.
Don't spend three months building a beautiful dashboard while your Spark pipelines are just demonstrations.

The dashboard is there to expose the engineering work happening underneath it.

Ultimately, when an interviewer asks, "Have you built a Data Engineering platform?", you should be able to open this project, demonstrate a real CDC event moving through Kafka and Spark, show how it is stored in your Data Lake, and explain how you monitor and recover the pipeline when something fails. That's the kind of demonstration that makes this project valuable.


