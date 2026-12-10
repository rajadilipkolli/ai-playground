# neo4j-springai

## Architecture

```mermaid
flowchart TD
    %% Define Styles / Legend
    classDef userReq fill:#cc6699,stroke:#555555,stroke-width:2px;
    classDef coordinator fill:#6688cc,stroke:#555555,stroke-width:2px;
    classDef searchEngine fill:#66aa66,stroke:#555555,stroke-width:2px;

    subgraph Startup Flow
        Init["Initializer"]:::coordinator
        AddStore[("VectorStore.add()<br/>(Neo4j)")]:::searchEngine
        
        Init --> AddStore
    end

    subgraph Query Flow
        Endpoint(["POST /api/ai/query"]):::userReq
        Service["Neo4jVectorStoreService"]:::coordinator
        SearchStore[("VectorStore.similaritySearch()<br/>(Neo4j Vector Index)")]:::searchEngine
        Results(["Response"]):::userReq
        
        Endpoint --> Service
        Service --> SearchStore
        SearchStore --> Results
    end
```

### Run tests

```shell
./mvnw clean verify
```

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:373ccef49f6b95b076fabcbc097359a0ad89bdf34121d82c25645d75e404d905 -->

### Run locally

From this module's directory, start [Ollama](https://docs.ollama.com/linux) in a separate terminal with `ollama serve` if it is not already running. Pull the configured embedding model and start Neo4j:

```shell
ollama pull mxbai-embed-large
docker compose -f docker/docker-compose.yml up -d
```

Wait for Neo4j to accept connections at `bolt://localhost:7687`. If you are reusing data from the OpenAI version, follow the migration below before starting Spring Boot. For a fresh database, start the app directly:

```shell
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

#### Migrate existing OpenAI embeddings once

The local Compose setup keeps the Neo4j data across restarts. The Ollama model uses 1024 dimensions, and `initialize-schema=true` only creates a missing index. Dropping the index alone leaves the old embeddings on disk.

1. Stop the Spring Boot app, keep Neo4j running, and back up the database if it contains data you need. Open Cypher Shell using the credentials in `application-local.properties`:

   ```shell
   docker compose -f docker/docker-compose.yml exec neo4j cypher-shell -u neo4j -d neo4j
   ```

2. Drop the existing vector index before starting the app with the new model:

   ```cypher
   DROP INDEX `spring-ai-document-index` IF EXISTS;
   ```

3. If the database contains only the two bundled demo documents, remove their legacy copies. The startup initializer will re-embed both texts with Ollama.

   ```cypher
   MATCH (d:Document)
   WHERE d.text IN ['I like football.', 'The weather is good today.']
     AND size(d.embedding) <> 1024
   DELETE d;
   ```

   If you have documents to keep, skip the deletion and keep their IDs, text, and metadata for re-ingestion.

4. Start Spring Boot using the command above to recreate the index and re-embed the demo texts. For any documents you kept, use `VectorStore.add(...)` with their original IDs, text, and metadata to replace their embeddings in place. The startup initializer only embeds the two bundled texts.
5. Before sending queries, verify that the recreated index is `ONLINE` with dimension `1024` and that `documentsNeedingEmbeddings` is zero:

   ```cypher
   SHOW VECTOR INDEXES YIELD name, state, options
   WHERE name = 'spring-ai-document-index'
   RETURN state, options.indexConfig['vector.dimensions'] AS dimensions;

   MATCH (d:Document)
   WHERE d.embedding IS NULL OR size(d.embedding) <> 1024
   RETURN count(d) AS documentsNeedingEmbeddings;
   ```


<!-- /coderabbit-ai-generated:v1 -->
### Using Testcontainers at Development Time
You can run `TestApplication.java` from your IDE directly.
You can also run the application using Maven as follows:

```shell
./mvnw spotless:apply spring-boot:test-run
```

### Useful Links
* Swagger UI: http://localhost:8080/swagger-ui.html
* Actuator Endpoint: http://localhost:8080/actuator
