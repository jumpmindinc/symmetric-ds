# symmetric-db

## Loading a schema

`IDbSchemaLoader.load()` returns a `Database` model. `AbstractDbSchemaLoader` builds that model by merging
the tables of one or more schema XML files, in order. It needs an `IDatabasePlatform` and works without the
SymmetricDS engine.

```java
public class MySchemaLoader extends AbstractDbSchemaLoader {
    public MySchemaLoader(IDatabasePlatform platform) {
        super(platform);
    }

    @Override
    protected List<String> getSchemaResourceNames() {
        return List.of("/my-schema.xml");
    }
}
```

```java
Database database = new MySchemaLoader(platform).load();
platform.alterTables(false, database.getTables());
```

A resource name is a file path, or a classpath resource with a leading `/`. Table and column names are
converted to the default letter case of the database.

### Missing resources

A missing resource fails the load with an `IoException`.

### Invalid XML

A syntax error, an unclosed element or a document with zero elements throws `DatabaseXmlParseException`, a
subclass of `IoException`. `AbstractDbSchemaLoader` adds the resource name to the message.

### Other sources

Override `loadResource` to read from another kind of source, or to tolerate a missing resource. An override
that reads with `DatabaseXmlUtil.read` keeps names as written in the XML. Call
`platform.alterCaseToMatchDatabaseDefaultCase(database)` to convert them.

## Reading one XML file

A single file needs no loader class. The platform reads a file path or a classpath resource, and converts table
and column names to the default letter case of the database when the second argument is `true`:

```java
Database database = platform.readDatabaseFromXml("/my-schema.xml", true);
platform.alterTables(false, database.getTables());
```

`DatabaseXmlUtil.read` needs no platform and keeps names as written in the XML. It accepts a file name, a
`File`, an `InputStream` or a `Reader`:

```java
try (InputStream stream = MyApp.class.getResourceAsStream("/my-schema.xml")) {
    Database database = DatabaseXmlUtil.read(stream);
}
```

### Views

The XML reader keeps `<view>` elements in `database.getViews()`, with names and columns. A view in the model
has no query, so `alterTables` and `alterDatabase` create and alter tables only. Create views with your own
SQL.

`AbstractDbSchemaLoader` merges the tables and views of all resources. View names keep the letter case of the
XML, and `SymmetricSchemaLoader` leaves them unprefixed.

## SymmetricDS schema

`SymmetricSchemaLoader` in symmetric-core loads `/symmetric-schema.xml` and `/console-schema.xml`. It skips
a missing `/console-schema.xml`, because the console schema is optional. A missing `/symmetric-schema.xml` or
an invalid resource fails the load.

A missing or invalid `auto.config.extra.tables` resource is logged as an error, and loading continues.

| Constructor | Result |
|---|---|
| `SymmetricSchemaLoader(platform)` | Tables as written in the XML |
| `SymmetricSchemaLoader(platform, customizers)` | Each customizer changes the model, in list order |

### Customizers

An `IDbSchemaCustomizer` changes the loaded model. `getParameterNames()` lists the parameters that control
the change. SymmetricDS checks those parameters at startup to detect that the schema needs an update.

A dialect adds its own customizers by overriding `createSchemaCustomizers()`:

```java
@Override
protected List<IDbSchemaCustomizer> createSchemaCustomizers() {
    List<IDbSchemaCustomizer> customizers = super.createSchemaCustomizers();
    customizers.add(new MyColumnCustomizer(parameterService));
    return customizers;
}
```

The dialect's customizers run first, then the table prefix is added, then the `auto.config.extra.tables`
resource is merged. As a result:

- A dialect customizer finds tables by their unprefixed names, such as `TableConstants.SYM_DATA`.
- Extra tables keep their names and column types as written.

A change that must also apply to extra tables goes in `createFinalSchemaCustomizers()`. Those customizers run
after the extra tables are merged, so SymmetricDS tables carry the table prefix at that point.

`readSymmetricSchemaFromXml()` is `final`. Use a customizer to change the SymmetricDS schema.
