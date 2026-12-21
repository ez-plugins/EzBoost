package com.skyblockexp.ezboost.storage;

import com.github.ezframework.jaloquent.exception.StorageException;
import com.github.ezframework.jaloquent.model.BaseModel;
import com.github.ezframework.jaloquent.model.ModelFactory;
import com.github.ezframework.jaloquent.model.ModelRepository;
import com.github.ezframework.jaloquent.store.sql.DataSourceJdbcStore;
import com.github.ezframework.javaquerybuilder.query.sql.SqlDialect;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/** Uses the native conflict syntax for SQLite and PostgreSQL writes. */
final class ConflictUpsertRepository<T extends BaseModel> extends ModelRepository<T> {
    private final DataSourceJdbcStore store;
    private final String table;
    private final List<String> columns;

    ConflictUpsertRepository(DataSourceJdbcStore store, String prefix, String table,
                             List<String> columns, ModelFactory<T> factory, SqlDialect dialect) {
        super(store, prefix, factory, dialect);
        this.store = store;
        this.table = identifier(table);
        this.columns = List.copyOf(columns);
        this.columns.forEach(ConflictUpsertRepository::identifier);
    }

    private static String identifier(String name) {
        if (!name.matches("[a-z_][a-z0-9_]*")) throw new IllegalArgumentException("Invalid SQL identifier");
        return "\"" + name + "\"";
    }

    @Override
    public void save(T model) throws StorageException {
        StringJoiner names = new StringJoiner(", ", "\"id\", ", "");
        StringJoiner placeholders = new StringJoiner(", ", "?, ", "");
        StringJoiner updates = new StringJoiner(", ");
        List<Object> values = new ArrayList<>();
        values.add(model.getId());
        var data = model.toMap();
        for (String column : columns) {
            String quoted = identifier(column);
            names.add(quoted);
            placeholders.add("?");
            updates.add(quoted + " = excluded." + quoted);
            values.add(data.get(column));
        }
        String sql = "INSERT INTO " + table + " (" + names + ") VALUES (" + placeholders
                + ") ON CONFLICT (\"id\") DO UPDATE SET " + updates;
        try {
            store.executeUpdate(sql, values);
        } catch (Exception ex) {
            throw new StorageException("Failed to save model: " + model.getId(), ex);
        }
    }
}
