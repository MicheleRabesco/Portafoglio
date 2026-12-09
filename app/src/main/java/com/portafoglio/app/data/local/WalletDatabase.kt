package com.portafoglio.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class WalletTypeConverters {
    @TypeConverter fun fromAccountType(v: AccountType): String = v.name
    @TypeConverter fun toAccountType(v: String): AccountType = AccountType.valueOf(v)

    @TypeConverter fun fromTransactionType(v: TransactionType): String = v.name
    @TypeConverter fun toTransactionType(v: String): TransactionType = TransactionType.valueOf(v)

    @TypeConverter fun fromCategoryType(v: CategoryType): String = v.name
    @TypeConverter fun toCategoryType(v: String): CategoryType = CategoryType.valueOf(v)

    @TypeConverter fun fromBudgetPeriod(v: BudgetPeriod): String = v.name
    @TypeConverter fun toBudgetPeriod(v: String): BudgetPeriod = BudgetPeriod.valueOf(v)

    @TypeConverter fun fromPaymentFrequency(v: PaymentFrequency): String = v.name
    @TypeConverter fun toPaymentFrequency(v: String): PaymentFrequency = PaymentFrequency.valueOf(v)

    @TypeConverter fun fromDebtType(v: DebtType): String = v.name
    @TypeConverter fun toDebtType(v: String): DebtType = DebtType.valueOf(v)
}

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        BudgetEntity::class,
        PlannedPaymentEntity::class,
        GoalEntity::class,
        DebtEntity::class
    ],
    version = 2,
    exportSchema = true
)
@TypeConverters(WalletTypeConverters::class)
abstract class WalletDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun budgetDao(): BudgetDao
    abstract fun plannedPaymentDao(): PlannedPaymentDao
    abstract fun goalDao(): GoalDao
    abstract fun debtDao(): DebtDao

    companion object {
        @Volatile
        private var INSTANCE: WalletDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN externalId TEXT DEFAULT NULL")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_transactions_externalId ON transactions(externalId)")
            }
        }

        fun getInstance(context: Context): WalletDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    WalletDatabase::class.java,
                    "portafoglio.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                INSTANCE?.let { seedCategoriesOnly(it) }
                            }
                        }
                    })
                    .build()
                INSTANCE = instance
                instance
            }
        }

        private suspend fun seedCategoriesOnly(db: WalletDatabase) {
            val categoryDao = db.categoryDao()
            if (categoryDao.getAllOnce().isNotEmpty()) return

            val defaultCategories = listOf(
                CategoryEntity(name = "Cibo e Bevande", type = CategoryType.EXPENSE, iconName = "restaurant", colorHex = 0xFFFF7043),
                CategoryEntity(name = "Spesa Supermercato", type = CategoryType.EXPENSE, iconName = "shopping_cart", colorHex = 0xFF66BB6A),
                CategoryEntity(name = "Shopping", type = CategoryType.EXPENSE, iconName = "shopping_bag", colorHex = 0xFFEC407A),
                CategoryEntity(name = "Casa e Bollette", type = CategoryType.EXPENSE, iconName = "home", colorHex = 0xFFFFA726),
                CategoryEntity(name = "Trasporti", type = CategoryType.EXPENSE, iconName = "directions_car", colorHex = 0xFF42A5F5),
                CategoryEntity(name = "Svago", type = CategoryType.EXPENSE, iconName = "movie", colorHex = 0xFFAB47BC),
                CategoryEntity(name = "Salute", type = CategoryType.EXPENSE, iconName = "medical_services", colorHex = 0xFFEF5350),
                CategoryEntity(name = "Abbonamenti", type = CategoryType.EXPENSE, iconName = "subscriptions", colorHex = 0xFF5C6BC0),
                CategoryEntity(name = "Viaggi", type = CategoryType.EXPENSE, iconName = "flight", colorHex = 0xFF26C6DA),
                CategoryEntity(name = "Altro", type = CategoryType.EXPENSE, iconName = "category", colorHex = 0xFF78909C),
                CategoryEntity(name = "Stipendio", type = CategoryType.INCOME, iconName = "work", colorHex = 0xFF00BFA5),
                CategoryEntity(name = "Freelance / Bonus", type = CategoryType.INCOME, iconName = "trending_up", colorHex = 0xFF26A69A),
                CategoryEntity(name = "Rimborsi / Regali", type = CategoryType.INCOME, iconName = "card_giftcard", colorHex = 0xFF9CCC65),
                CategoryEntity(name = "Investimenti", type = CategoryType.INCOME, iconName = "account_balance", colorHex = 0xFF29B6F6)
            )
            categoryDao.insertAll(defaultCategories)
        }
    }
}
