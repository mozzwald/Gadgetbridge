/*  Copyright (C) 2026 Dany Mestas

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.database.schema;

import android.database.sqlite.SQLiteDatabase;

import nodomain.freeyourgadget.gadgetbridge.database.DBUpdateScript;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.entities.WorkoutUploadDao;

/**
 * Adds the re-sync columns to WORKOUT_UPLOAD.
 * <p>
 * DaoMaster.createAllTables() only creates tables that are absent, so an install whose
 * WORKOUT_UPLOAD predates these columns keeps the narrower table and every upload record fails to
 * insert. Each column is therefore added on its own if it is missing, which is a no-op wherever
 * the table was created complete.
 */
public class GadgetbridgeUpdate_139 implements DBUpdateScript {
    @Override
    public void upgradeSchema(final SQLiteDatabase db) {
        addColumn(db, WorkoutUploadDao.Properties.PhotoMediaId.columnName, "INTEGER");
        addColumn(db, WorkoutUploadDao.Properties.SourceHash.columnName, "TEXT");
        addColumn(db, WorkoutUploadDao.Properties.PayloadHash.columnName, "TEXT");
        addColumn(db, WorkoutUploadDao.Properties.HadTrack.columnName, "INTEGER");
    }

    private void addColumn(final SQLiteDatabase db, final String column, final String type) {
        if (!DBHelper.existsColumn(WorkoutUploadDao.TABLENAME, column, db)) {
            db.execSQL("ALTER TABLE " + WorkoutUploadDao.TABLENAME
                    + " ADD COLUMN \"" + column + "\" " + type);
        }
    }

    @Override
    public void downgradeSchema(final SQLiteDatabase db) {
    }
}
