package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.sql.Column
import org.jetbrains.exposed.sql.ColumnType
import org.jetbrains.exposed.sql.Table

class FloatColumnType : ColumnType() {
    override fun sqlType() = "DOUBLE"
    override fun valueFromDB(value: Any): Any = (value as Number).toFloat()
}

fun Table.float(name: String): Column<Float> = registerColumn(name, FloatColumnType())
