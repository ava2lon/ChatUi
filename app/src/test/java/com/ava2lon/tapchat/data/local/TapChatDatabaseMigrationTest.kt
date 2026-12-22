            val database = Room.databaseBuilder(
                context,
                TapChatDatabase::class.java,
                databaseName
            ).addMigrations(
                TapChatDatabase.MIGRATION_1_2,
                TapChatDatabase.MIGRATION_2_3,
                TapChatDatabase.MIGRATION_3_4,
                TapChatDatabase.MIGRATION_4_5,
                TapChatDatabase.MIGRATION_5_6
            ).build()
            roomDatabase = database

            val migratedDb = database.openHelper.writableDatabase
            database.chatDao().getConversation("", "room-legacy-conversation").let { conversation ->
