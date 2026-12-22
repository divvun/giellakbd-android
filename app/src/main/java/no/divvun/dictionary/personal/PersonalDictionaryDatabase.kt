package no.divvun.dictionary.personal

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Language::class, Candidate::class, DictionaryWord::class, WordContext::class], version = 4, exportSchema = false)
abstract class PersonalDictionaryDatabase : RoomDatabase() {
    companion object {

        @Volatile
        private var INSTANCE: PersonalDictionaryDatabase? = null

        fun getInstance(context: Context): PersonalDictionaryDatabase =
                INSTANCE ?: synchronized(this) {
                    INSTANCE
                            ?: buildDatabase(context).also { INSTANCE = it }
                }

        /** Keyboards of one language, such as crk and crk-Cans, no longer replace each other's words. */
        private val LANGUAGES_BY_WHOLE_TAG = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX index_languages_language")
                db.execSQL("CREATE UNIQUE INDEX index_languages_language_country_variant ON languages (language, country, variant)")
            }
        }

        private fun buildDatabase(context: Context) =
                Room.databaseBuilder(context.applicationContext,
                        PersonalDictionaryDatabase::class.java, "personal_dictionaries.db")
                        .addMigrations(LANGUAGES_BY_WHOLE_TAG)
                        // TODO, remove destructive migrations
                        .fallbackToDestructiveMigration()
                        // TODO, Do not work on main thread unless needed.
                        .allowMainThreadQueries()
                        .build()
    }

    abstract fun candidatesDao(): CandidatesDao
    abstract fun dictionaryDao(): DictionaryDao
}

