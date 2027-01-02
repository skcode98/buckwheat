package com.danilkinkin.buckwheat.di

import androidx.room.*
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.AgentArtifactDao
import com.danilkinkin.buckwheat.data.dao.AgentConversationDao
import com.danilkinkin.buckwheat.data.dao.AgentMessageDao
import com.danilkinkin.buckwheat.data.dao.BalanceSnapshotDao
import com.danilkinkin.buckwheat.data.dao.AssetDao
import com.danilkinkin.buckwheat.data.dao.CategoryKeywordRuleDao
import com.danilkinkin.buckwheat.data.dao.DebtDao
import com.danilkinkin.buckwheat.data.dao.MerchantRuleDao
import com.danilkinkin.buckwheat.data.dao.SavedTransactionFilterDao
import com.danilkinkin.buckwheat.data.dao.BudgetPeriodDao
import com.danilkinkin.buckwheat.data.dao.RecurringDao
import com.danilkinkin.buckwheat.data.dao.RuleDao
import com.danilkinkin.buckwheat.data.dao.SavedCategoryDao
import com.danilkinkin.buckwheat.data.dao.SavedTagDao
import com.danilkinkin.buckwheat.data.dao.SavingsGoalDao
import com.danilkinkin.buckwheat.data.dao.TagNormalizationDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillDetailDao
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.billbreakdown.data.BillItemDao
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AgentArtifact
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordRule
import com.danilkinkin.buckwheat.data.entities.MerchantRule
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.AssetEntity
import com.danilkinkin.buckwheat.data.entities.AssetValuationEntity
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.DebtEntity
import com.danilkinkin.buckwheat.data.entities.SavedTransactionFilter
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.RuleApplication
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.data.entities.SavedTag
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionRule

// Database schema version used by the backup header (schemaVersion).
// Keep in sync with @Database(version = ...) below.
const val DB_VERSION = 38

class AutoMigration1to2 : AutoMigrationSpec

@DeleteColumn.Entries(
    DeleteColumn(
        tableName = "Spent",
        columnName = "deleted"
    )
)
class AutoMigration2to3 : AutoMigrationSpec

// Preparing for remove storage table
class AutoMigration3to4 : AutoMigrationSpec

// Rename Spent to Transaction
val AutoMigration4to5: Migration = object : Migration(4, 5) {
    override fun migrate(database: SupportSQLiteDatabase) {
        // Create the new "transactions" table
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `transactions` " +
                    "(`type` TEXT NOT NULL, " +
                    "`value` TEXT NOT NULL, " +
                    "`date` INTEGER NOT NULL, " +
                    "`comment` TEXT NOT NULL DEFAULT '', " +
                    "`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
        )

        // Copy data from the old "Spent" table to the new "transactions" table
        database.execSQL(
            "INSERT INTO `transactions` (`type`, `value`, `date`, `comment`) " +
                    "SELECT 'SPENT', `value`, `date`, `comment` FROM `Spent`"
        )

        // Drop the old "Spent" table
        database.execSQL("DROP TABLE IF EXISTS `Spent`")
    }
}

// Create saved_tags table for persistent tag management
val AutoMigration5to6: Migration = object : Migration(5, 6) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `saved_tags` " +
                    "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL)"
        )
    }
}

// Create recurring_templates and savings_goals tables
class AutoMigration7to8 : AutoMigrationSpec

// Create archive tables for completed budget periods
val AutoMigration6to7: Migration = object : Migration(6, 7) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `budget_periods` " +
                    "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`budget` TEXT NOT NULL, " +
                    "`start_date` INTEGER NOT NULL, " +
                    "`finish_date` INTEGER NOT NULL, " +
                    "`actual_finish_date` INTEGER, " +
                    "`currency_code` TEXT NOT NULL DEFAULT '', " +
                    "`total_spent` TEXT NOT NULL)"
        )
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `archived_transactions` " +
                    "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`period_id` INTEGER NOT NULL, " +
                    "`type` TEXT NOT NULL, " +
                    "`value` TEXT NOT NULL, " +
                    "`date` INTEGER NOT NULL, " +
                    "`comment` TEXT NOT NULL DEFAULT '', " +
                    "FOREIGN KEY (`period_id`) REFERENCES `budget_periods`(`id`) ON DELETE CASCADE)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_archived_transactions_period_id` " +
                    "ON `archived_transactions`(`period_id`)"
        )
    }
}

// Make saved_tags.name unique (dedupe first, since legacy data may contain duplicates)
val AutoMigration8to9: Migration = object : Migration(8, 9) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "DELETE FROM `saved_tags` WHERE `id` NOT IN " +
                    "(SELECT MIN(`id`) FROM `saved_tags` GROUP BY `name`)"
        )
        database.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_tags_name` ON `saved_tags`(`name`)"
        )
    }
}

// Add is_imported to budget_periods for month buckets created from CSV imports
val AutoMigration9to10: Migration = object : Migration(9, 10) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `budget_periods` ADD COLUMN `is_imported` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

// Add category to transactions for the AI-assigned spend categories shown in analytics
val AutoMigration10to11: Migration = object : Migration(10, 11) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `transactions` ADD COLUMN `category` TEXT"
        )
    }
}

// Create saved_categories table for user-managed custom categories
val AutoMigration11to12: Migration = object : Migration(11, 12) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `saved_categories` " +
                    "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL)"
        )
        database.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_categories_name` " +
                    "ON `saved_categories`(`name`)"
        )
    }
}

// Add emoji to saved_categories so custom categories can carry a user-picked emoji
val AutoMigration12to13: Migration = object : Migration(12, 13) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `saved_categories` ADD COLUMN `emoji` TEXT NOT NULL DEFAULT ''"
        )
    }
}

// Add category to archived_transactions so archived (historical) spends carry the
// offline/AI-assigned spend category shown in the past-period analytics view
val AutoMigration13to14: Migration = object : Migration(13, 14) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `archived_transactions` ADD COLUMN `category` TEXT"
        )
    }
}

// Drop legacy storage table (migrated to DataStore long ago)
val AutoMigration14to15: Migration = object : Migration(14, 15) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("DROP TABLE IF EXISTS `storage`")
    }
}

// Add composite index on (type, date) for the hot query path in periodCategoryTotal
val AutoMigration15to16: Migration = object : Migration(15, 16) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_transactions_type_date` ON `transactions`(`type`, `date`)"
        )
    }
}

// Auto-migration for chat_messages table (v16 → v17), kept for schema history.
class AutoMigration16to17 : AutoMigrationSpec

// v17 → v18 replaces the flat chat_messages table with the plan §8 agent tables
// (conversations/messages/artifacts). Room generates the creates; chat_messages is
// dropped explicitly since the flat rows were never shipped behind the off-by-default switch.
@DeleteTable.Entries(
    DeleteTable(
        tableName = "chat_messages",
    )
)
class AutoMigration17to18 : AutoMigrationSpec

// Create pending_captures for notification auto-capture (Item 1): parsed money movements
// waiting for explicit user confirmation before they become transactions.
val AutoMigration18to19: Migration = object : Migration(18, 19) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `pending_captures` " +
                    "(`package_name` TEXT NOT NULL, " +
                    "`amount` TEXT NOT NULL, " +
                    "`type` TEXT NOT NULL, " +
                    "`merchant` TEXT NOT NULL, " +
                    "`currency_code` TEXT, " +
                    "`detected_at` INTEGER NOT NULL, " +
                    "`dedup_key` TEXT NOT NULL, " +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
        )
        database.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_pending_captures_dedup_key` " +
                    "ON `pending_captures`(`dedup_key`)"
        )
    }
}

// Multi-account support (Item 2): accounts table plus a nullable account_id on
// transactions/archived_transactions. Existing rows keep account_id NULL, which means
// the default account; the migration seeds that default ("Cash", first row) so legacy
// balances have a home from the first launch on v20.
val AutoMigration19to20: Migration = object : Migration(19, 20) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `accounts` " +
                    "(`name` TEXT NOT NULL, " +
                    "`type` TEXT NOT NULL, " +
                    "`currency_code` TEXT NOT NULL, " +
                    "`initial_balance` TEXT NOT NULL, " +
                    "`archived` INTEGER NOT NULL, " +
                    "`created_at` INTEGER NOT NULL, " +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
        )
        database.execSQL(
            "INSERT INTO `accounts` (`name`, `type`, `currency_code`, `initial_balance`, `archived`, `created_at`) " +
                    "VALUES ('Cash', 'CASH', '', '0', 0, CAST(strftime('%s', 'now') AS INTEGER) * 1000)"
        )
        database.execSQL(
            "ALTER TABLE `transactions` ADD COLUMN `account_id` INTEGER"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_transactions_account_id` " +
                    "ON `transactions`(`account_id`)"
        )
        database.execSQL(
            "ALTER TABLE `archived_transactions` ADD COLUMN `account_id` INTEGER"
        )
    }
}

// Transfers + capture intelligence (v20 → v21): destination account on transactions and
// archived rows, last-4 account hint on accounts, and the matched/picked account on
// pending captures. All nullable/defaulted so existing rows keep their meaning.
val AutoMigration20to21: Migration = object : Migration(20, 21) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `transactions` ADD COLUMN `to_account_id` INTEGER"
        )
        database.execSQL(
            "ALTER TABLE `archived_transactions` ADD COLUMN `to_account_id` INTEGER"
        )
        database.execSQL(
            "ALTER TABLE `accounts` ADD COLUMN `last4_digits` TEXT NOT NULL DEFAULT ''"
        )
        database.execSQL(
            "ALTER TABLE `pending_captures` ADD COLUMN `account_id` INTEGER"
        )
    }
}

// Pinned default account (v21 → v22): is_default flag on accounts. Existing rows keep
// the lowest-id fallback until the user pins one explicitly.
val AutoMigration21to22: Migration = object : Migration(21, 22) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `accounts` ADD COLUMN `is_default` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

// Budget-marker flag (v22 → v23): synthetic budget INCOME rows become distinguishable
// from real income. Existing markers are tagged by their signature (INCOME + blank
// comment + null account) — imported salary rows carry a description and survive.
val AutoMigration22to23: Migration = object : Migration(22, 23) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `transactions` ADD COLUMN `budget_marker` INTEGER NOT NULL DEFAULT 0"
        )
        database.execSQL(
            "ALTER TABLE `archived_transactions` ADD COLUMN `budget_marker` INTEGER NOT NULL DEFAULT 0"
        )
        database.execSQL(
            "UPDATE `transactions` SET `budget_marker` = 1 " +
                "WHERE `type` = 'INCOME' AND `comment` = '' AND `account_id` IS NULL"
        )
        database.execSQL(
            "UPDATE `archived_transactions` SET `budget_marker` = 1 " +
                "WHERE `type` = 'INCOME' AND `comment` = '' AND `account_id` IS NULL"
        )
    }
}

// Bill breakdown (v23 → v24): receipt-level children of an expense. The parent link is a
// logical FK (unique index, no SQLite FK) because transactions.uid is regenerated on edit.
val Migration23to24: Migration = object : Migration(23, 24) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `bill_details` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`parent_transaction_id` INTEGER NOT NULL, " +
                "`merchant_name` TEXT, " +
                "`bill_date` INTEGER NOT NULL, " +
                "`receipt_image_path` TEXT, " +
                "`ocr_status` TEXT NOT NULL, " +
                "`verification_status` TEXT NOT NULL, " +
                "`subtotal` TEXT, " +
                "`tax_total` TEXT, " +
                "`discount_total` TEXT, " +
                "`extracted_total` TEXT, " +
                "`created_at` INTEGER NOT NULL, " +
                "`updated_at` INTEGER NOT NULL)"
        )
        database.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_bill_details_parent_transaction_id` " +
                "ON `bill_details` (`parent_transaction_id`)"
        )
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `bill_items` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`bill_detail_id` INTEGER NOT NULL, " +
                "`item_name` TEXT NOT NULL, " +
                "`category` TEXT, " +
                "`quantity` TEXT NOT NULL, " +
                "`unit_price` TEXT NOT NULL, " +
                "`line_total` TEXT NOT NULL, " +
                "`confidence_score` REAL NOT NULL, " +
                "`is_edited` INTEGER NOT NULL, " +
                "`position` INTEGER NOT NULL, " +
                "`created_at` INTEGER NOT NULL, " +
                "FOREIGN KEY(`bill_detail_id`) REFERENCES `bill_details`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_bill_items_bill_detail_id` ON `bill_items` (`bill_detail_id`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_bill_items_item_name` ON `bill_items` (`item_name`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_bill_items_category` ON `bill_items` (`category`)"
        )
    }
}

// Accounts upgrade (v24 → v25): balance checkpoints + the look/credit fields.
// One migration for all three account slices (A checkpoint, C credit limit, D icon/color)
// so the expensive migration-test loop runs once.
val Migration24to25: Migration = object : Migration(24, 25) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `balance_snapshots` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`account_id` INTEGER NOT NULL, " +
                "`balance` TEXT NOT NULL, " +
                "`snapshot_date` INTEGER NOT NULL, " +
                "`note` TEXT NOT NULL, " +
                "`created_at` INTEGER NOT NULL)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_balance_snapshots_account_id` " +
                "ON `balance_snapshots` (`account_id`)"
        )
        database.execSQL(
            "ALTER TABLE `accounts` ADD COLUMN `credit_limit` TEXT NOT NULL DEFAULT '0'"
        )
        database.execSQL(
            "ALTER TABLE `accounts` ADD COLUMN `icon` TEXT NOT NULL DEFAULT ''"
        )
        database.execSQL(
            "ALTER TABLE `accounts` ADD COLUMN `color` INTEGER NOT NULL DEFAULT -1"
        )
    }
}

// Capture evidence cluster (v25 → v26): lifecycle/tombstone columns on pending captures
// (F2 hybrid dedup + F3 evidence lifecycle + F15 review) and the metadata-only rejection
// inbox (F3). No raw notification text is stored anywhere: fingerprint is one-way.
val Migration25to26: Migration = object : Migration(25, 26) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE `pending_captures` ADD COLUMN `reference` TEXT")
        database.execSQL("ALTER TABLE `pending_captures` ADD COLUMN `fingerprint` TEXT")
        database.execSQL(
            "ALTER TABLE `pending_captures` ADD COLUMN `status` TEXT NOT NULL DEFAULT 'PENDING'"
        )
        database.execSQL("ALTER TABLE `pending_captures` ADD COLUMN `merge_score` REAL")
        database.execSQL("ALTER TABLE `pending_captures` ADD COLUMN `linked_transaction_id` INTEGER")
        database.execSQL("ALTER TABLE `pending_captures` ADD COLUMN `resolved_at` INTEGER")
        database.execSQL(
            "ALTER TABLE `pending_captures` ADD COLUMN `repost_count` INTEGER NOT NULL DEFAULT 0"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_pending_captures_status_detected_at` " +
                "ON `pending_captures` (`status`, `detected_at`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_pending_captures_reference` " +
                "ON `pending_captures` (`reference`)"
        )
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `capture_rejections` (" +
                "`package_name` TEXT NOT NULL, " +
                "`reason` TEXT NOT NULL, " +
                "`detected_at` INTEGER NOT NULL, " +
                "`notification_key` TEXT, " +
                "`resolved_at` INTEGER, " +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_capture_rejections_detected_at` " +
                "ON `capture_rejections` (`detected_at`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_capture_rejections_package_name` " +
                "ON `capture_rejections` (`package_name`)"
        )
    }
}

// Soft delete (v26 → v27): tombstone columns on the active transactions table so a
// removal can be undone exactly (same uid, bill link intact) and purged later. Archived
// rows are immutable history and keep their hard-delete lifecycle. The deleted_at index
// serves the purge query; is_deleted alone is low cardinality and stays unindexed.
val Migration26to27: Migration = object : Migration(26, 27) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `transactions` ADD COLUMN `is_deleted` INTEGER NOT NULL DEFAULT 0"
        )
        database.execSQL("ALTER TABLE `transactions` ADD COLUMN `deleted_at` INTEGER")
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_transactions_deleted_at` " +
                "ON `transactions`(`deleted_at`)"
        )
    }
}

// Rules engine (v27 → v28): user-defined automation rules and their audit trail.
// Pure CREATE TABLE/INDEX, no data rewrite. rule_applications.rule_id is a logical
// reference (no FK) so deleting a rule keeps the automation history.
val Migration27to28: Migration = object : Migration(27, 28) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `rules` (" +
                "`name` TEXT NOT NULL, " +
                "`description` TEXT NOT NULL DEFAULT '', " +
                "`priority` INTEGER NOT NULL DEFAULT 100, " +
                "`is_active` INTEGER NOT NULL DEFAULT 1, " +
                "`is_template` INTEGER NOT NULL DEFAULT 0, " +
                "`conditions_json` TEXT NOT NULL, " +
                "`actions_json` TEXT NOT NULL, " +
                "`created_at` INTEGER NOT NULL, " +
                "`updated_at` INTEGER NOT NULL, " +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_rules_priority_is_active` " +
                "ON `rules` (`priority`, `is_active`)"
        )
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `rule_applications` (" +
                "`rule_id` INTEGER NOT NULL, " +
                "`rule_name` TEXT NOT NULL, " +
                "`transaction_uid` INTEGER, " +
                "`transaction_signature` TEXT NOT NULL, " +
                "`fields_modified_json` TEXT NOT NULL, " +
                "`blocked` INTEGER NOT NULL DEFAULT 0, " +
                "`applied_at` INTEGER NOT NULL, " +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_rule_applications_rule_id` " +
                "ON `rule_applications` (`rule_id`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_rule_applications_transaction_uid` " +
                "ON `rule_applications` (`transaction_uid`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_rule_applications_applied_at` " +
                "ON `rule_applications` (`applied_at`)"
        )
    }
}

// Merchant/category learning (v28 → v29): durable merchant -> category rules, ordered
// include/exclude keyword rules per category, an explicit category lock on current and
// archived spends, and the built-in seed identity on saved categories. Pure
// CREATE/ALTER with defaults, no data rewrite: every existing row stays valid and
// unlocked, so the first user correction is what starts the learning.
val Migration28to29: Migration = object : Migration(28, 29) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `transactions` ADD COLUMN `category_locked` INTEGER NOT NULL DEFAULT 0"
        )
        database.execSQL(
            "ALTER TABLE `archived_transactions` ADD COLUMN `category_locked` INTEGER NOT NULL DEFAULT 0"
        )
        database.execSQL(
            "ALTER TABLE `saved_categories` ADD COLUMN `seed_name` TEXT NOT NULL DEFAULT ''"
        )
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `merchant_rules` (" +
                "`pattern` TEXT NOT NULL, " +
                "`category` TEXT NOT NULL, " +
                "`locked_by_user` INTEGER NOT NULL DEFAULT 0, " +
                "`source` TEXT NOT NULL DEFAULT 'USER', " +
                "`hit_count` INTEGER NOT NULL DEFAULT 0, " +
                "`created_at` INTEGER NOT NULL, " +
                "`updated_at` INTEGER NOT NULL, " +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
        )
        database.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_merchant_rules_pattern` " +
                "ON `merchant_rules` (`pattern`)"
        )
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `category_keyword_rules` (" +
                "`category` TEXT NOT NULL, " +
                "`keyword` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL DEFAULT 'INCLUDE', " +
                "`position` INTEGER NOT NULL DEFAULT 0, " +
                "`created_at` INTEGER NOT NULL, " +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_category_keyword_rules_category_position` " +
                "ON `category_keyword_rules` (`category`, `position`)"
        )
    }
}

// Recurring/subscription lifecycle (v29 → v30, F12): cadence, anchor/next/last dates,
// lifecycle state/source, optional mandate key and category on recurring templates.
// Every added column is defaulted (monthly/active/manual), so existing rows behave
// exactly as before; next_payment_date stays NULL and is derived lazily from
// day_of_month, which avoids a date-math backfill inside SQL.
val Migration29to30: Migration = object : Migration(29, 30) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `recurring_templates` ADD COLUMN `cadence` TEXT NOT NULL DEFAULT 'MONTHLY'"
        )
        database.execSQL("ALTER TABLE `recurring_templates` ADD COLUMN `anchor_date` INTEGER")
        database.execSQL("ALTER TABLE `recurring_templates` ADD COLUMN `next_payment_date` INTEGER")
        database.execSQL("ALTER TABLE `recurring_templates` ADD COLUMN `last_paid_date` INTEGER")
        database.execSQL(
            "ALTER TABLE `recurring_templates` ADD COLUMN `state` TEXT NOT NULL DEFAULT 'ACTIVE'"
        )
        database.execSQL(
            "ALTER TABLE `recurring_templates` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'MANUAL'"
        )
        database.execSQL("ALTER TABLE `recurring_templates` ADD COLUMN `mandate_key` TEXT")
        database.execSQL("ALTER TABLE `recurring_templates` ADD COLUMN `category` TEXT")
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_recurring_templates_state_next_payment_date` " +
                "ON `recurring_templates` (`state`, `next_payment_date`)"
        )
    }
}

// Category provenance (v30 → v31, F13): who assigned the persisted category. Nullable
// with no default on purpose - a legacy row has unknown provenance and must not be
// mistaken for a user choice. Rows the user explicitly locked are the one thing we do
// know: they were set by the user, so they are tagged USER and keep feeding merchant
// memory after the upgrade.
val Migration30to31: Migration = object : Migration(30, 31) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE `transactions` ADD COLUMN `category_source` TEXT")
        database.execSQL("ALTER TABLE `archived_transactions` ADD COLUMN `category_source` TEXT")
        database.execSQL(
            "UPDATE `transactions` SET `category_source` = 'USER' " +
                "WHERE `category_locked` = 1 AND `category` IS NOT NULL AND `category` != ''"
        )
        database.execSQL(
            "UPDATE `archived_transactions` SET `category_source` = 'USER' " +
                "WHERE `category_locked` = 1 AND `category` IS NOT NULL AND `category` != ''"
        )
    }
}

// Budget plan scope (v31 → v32, F11 phase 2): the active period's period preset,
// track/expense type, account filter and paused flag are archived with the period.
// Every column is defaulted, so existing rows keep today's behavior: custom range,
// all transactions, expense budget, all accounts, not paused. The start-date index
// backs period lookup/pruning.
val Migration31to32: Migration = object : Migration(31, 32) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `budget_periods` ADD COLUMN `period_type` TEXT NOT NULL DEFAULT 'CUSTOM'"
        )
        database.execSQL(
            "ALTER TABLE `budget_periods` ADD COLUMN `track_type` TEXT NOT NULL DEFAULT 'ALL'"
        )
        database.execSQL(
            "ALTER TABLE `budget_periods` ADD COLUMN `budget_type` TEXT NOT NULL DEFAULT 'EXPENSE'"
        )
        database.execSQL(
            "ALTER TABLE `budget_periods` ADD COLUMN `account_ids` TEXT NOT NULL DEFAULT ''"
        )
        database.execSQL(
            "ALTER TABLE `budget_periods` ADD COLUMN `paused` INTEGER NOT NULL DEFAULT 0"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_budget_periods_start_date` " +
                "ON `budget_periods` (`start_date`)"
        )
    }
}

// Notification auto-capture removal (v32 → v33): drop the device-local capture tables
// and their indexes. Historical migrations stay intact so older databases still reach v32.
val Migration32to33: Migration = object : Migration(32, 33) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("DROP TABLE IF EXISTS `pending_captures`")
        database.execSQL("DROP TABLE IF EXISTS `capture_rejections`")
    }
}

// Unknown historical methods stay null, including archived payments.
val Migration33to34: Migration = object : Migration(33, 34) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE transactions ADD COLUMN payment_method TEXT")
        database.execSQL("ALTER TABLE archived_transactions ADD COLUMN payment_method TEXT")
        for (column in listOf("bank_group", "default_method", "debit_cards")) {
            database.execSQL("ALTER TABLE accounts ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
        }
    }
}

val Migration34to35: Migration = object : Migration(34, 35) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE transactions ADD COLUMN note TEXT")
        database.execSQL("ALTER TABLE archived_transactions ADD COLUMN note TEXT")
    }
}

// Recurring-charge provenance (v35 -> v36). Nullable on purpose: legacy rows have
// unknown origin and must not be guessed from date/comment/amount heuristics.
val Migration35to36: Migration = object : Migration(35, 36) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE transactions ADD COLUMN recurring_template_id INTEGER")
        database.execSQL(
            "ALTER TABLE archived_transactions ADD COLUMN recurring_template_id INTEGER"
        )
    }
}

// Experimental mood estimate + provenance (v36 -> v37). Nullable so legacy rows stay
// untagged until the local background tagger runs; manual rows are never overwritten.
val Migration36to37: Migration = object : Migration(36, 37) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE transactions ADD COLUMN mood_score INTEGER")
        database.execSQL("ALTER TABLE transactions ADD COLUMN mood_source TEXT")
        database.execSQL("ALTER TABLE archived_transactions ADD COLUMN mood_score INTEGER")
        database.execSQL("ALTER TABLE archived_transactions ADD COLUMN mood_source TEXT")
    }
}

// v37 -> v38: P2 debts/assets/valuations + transaction links, P3 saved filters,
// P4 transaction statuses + recurrence end fields. All changes are additive so legacy
// rows keep counting (status NULL, debt NULL, recurrence NEVER).
val Migration37to38: Migration = object : Migration(37, 38) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `debts` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `direction` TEXT NOT NULL, " +
                "`initial_amount` TEXT NOT NULL, `currency` TEXT NOT NULL, " +
                "`opened_at` INTEGER NOT NULL, `closed_at` INTEGER, `note` TEXT)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_debts_direction_opened_at` ON `debts` (`direction`, `opened_at`)"
        )
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `assets` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`initial_value` TEXT NOT NULL, `acquired_at` INTEGER NOT NULL, " +
                "`linked_debt_id` INTEGER, `note` TEXT, `archived` INTEGER NOT NULL, " +
                "`created_at` INTEGER NOT NULL)"
        )
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_assets_linked_debt_id` ON `assets` (`linked_debt_id`)")
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_assets_archived` ON `assets` (`archived`)")
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `asset_valuations` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`asset_id` INTEGER NOT NULL, `date` INTEGER NOT NULL, " +
                "`value` TEXT NOT NULL, `note` TEXT)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_asset_valuations_asset_id_date` ON `asset_valuations` (`asset_id`, `date`)"
        )
        database.execSQL("ALTER TABLE `transactions` ADD COLUMN `status` TEXT")
        database.execSQL("ALTER TABLE `transactions` ADD COLUMN `debt_id` INTEGER")
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_debt_id` ON `transactions` (`debt_id`)")
        database.execSQL("ALTER TABLE `archived_transactions` ADD COLUMN `status` TEXT")
        database.execSQL("ALTER TABLE `archived_transactions` ADD COLUMN `debt_id` INTEGER")
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_archived_transactions_debt_id` ON `archived_transactions` (`debt_id`)"
        )
        database.execSQL("ALTER TABLE `recurring_templates` ADD COLUMN `end_mode` TEXT NOT NULL DEFAULT 'NEVER'")
        database.execSQL("ALTER TABLE `recurring_templates` ADD COLUMN `end_date` INTEGER")
        database.execSQL("ALTER TABLE `recurring_templates` ADD COLUMN `remaining_count` INTEGER")
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `saved_transaction_filters` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `spec_json` TEXT NOT NULL, " +
                "`spec_version` INTEGER NOT NULL DEFAULT 1, " +
                "`sort_order` INTEGER NOT NULL DEFAULT 0, " +
                "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)"
        )
        database.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_transaction_filters_name` ON `saved_transaction_filters` (`name`)"
        )
    }
}

@Database(
    entities = [Transaction::class, SavedTag::class, SavedCategory::class, BudgetPeriod::class, ArchivedTransaction::class, RecurringTemplate::class, SavingsGoal::class, AgentConversation::class, AgentMessage::class, AgentArtifact::class, Account::class, BillDetail::class, BillItem::class, BalanceSnapshot::class, TransactionRule::class, RuleApplication::class, MerchantRule::class, CategoryKeywordRule::class, DebtEntity::class, AssetEntity::class, AssetValuationEntity::class, SavedTransactionFilter::class],
    version = DB_VERSION,
    autoMigrations = [
        AutoMigration(from = 1, to = 2, spec = AutoMigration1to2::class),
        AutoMigration(from = 2, to = 3, spec = AutoMigration2to3::class),
        AutoMigration(from = 3, to = 4, spec = AutoMigration3to4::class),
        AutoMigration(from = 7, to = 8, spec = AutoMigration7to8::class),
        AutoMigration(from = 16, to = 17, spec = AutoMigration16to17::class),
        AutoMigration(from = 17, to = 18, spec = AutoMigration17to18::class),
    ],
    exportSchema = true
)
@TypeConverters(RoomConverters::class)
abstract class DatabaseModule : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao

    abstract fun savedTagDao(): SavedTagDao

    abstract fun tagNormalizationDao(): TagNormalizationDao

    abstract fun ruleDao(): RuleDao

    abstract fun merchantRuleDao(): MerchantRuleDao

    abstract fun categoryKeywordRuleDao(): CategoryKeywordRuleDao

    abstract fun savedCategoryDao(): SavedCategoryDao

    abstract fun budgetPeriodDao(): BudgetPeriodDao

    abstract fun recurringDao(): RecurringDao

    abstract fun savingsGoalDao(): SavingsGoalDao

    abstract fun agentConversationDao(): AgentConversationDao

    abstract fun agentMessageDao(): AgentMessageDao

    abstract fun agentArtifactDao(): AgentArtifactDao

    abstract fun accountDao(): AccountDao

    abstract fun billDetailDao(): BillDetailDao

    abstract fun billItemDao(): BillItemDao

    abstract fun balanceSnapshotDao(): BalanceSnapshotDao

    abstract fun debtDao(): DebtDao

    abstract fun assetDao(): AssetDao

    abstract fun savedTransactionFilterDao(): SavedTransactionFilterDao

    companion object {
        val MANUAL_MIGRATIONS = arrayOf<Migration>(
            AutoMigration4to5, AutoMigration5to6, AutoMigration6to7, AutoMigration8to9,
            AutoMigration9to10, AutoMigration10to11, AutoMigration11to12, AutoMigration12to13,
            AutoMigration13to14, AutoMigration14to15, AutoMigration15to16, AutoMigration18to19,
            AutoMigration19to20, AutoMigration20to21, AutoMigration21to22, AutoMigration22to23,
            Migration23to24, Migration24to25, Migration25to26, Migration26to27, Migration27to28,
            Migration28to29, Migration29to30, Migration30to31, Migration31to32,
            Migration32to33,
            Migration33to34, Migration34to35, Migration35to36, Migration36to37, Migration37to38
        )
    }
}
