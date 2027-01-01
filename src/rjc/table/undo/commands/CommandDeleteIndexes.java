/**************************************************************************
 *  Copyright (C) 2026 by Richard Crook                                   *
 *  https://github.com/dazzle50/JTableFX                                  *
 *                                                                        *
 *  This program is free software: you can redistribute it and/or modify  *
 *  it under the terms of the GNU General Public License as published by  *
 *  the Free Software Foundation, either version 3 of the License, or     *
 *  (at your option) any later version.                                   *
 *                                                                        *
 *  This program is distributed in the hope that it will be useful,       *
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of        *
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the         *
 *  GNU General Public License for more details.                          *
 *                                                                        *
 *  You should have received a copy of the GNU General Public License     *
 *  along with this program.  If not, see http://www.gnu.org/licenses/    *
 **************************************************************************/

package rjc.table.undo.commands;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.BiFunction;

import javafx.geometry.Orientation;
import rjc.table.data.IDataInsertDeleteColumns;
import rjc.table.data.IDataInsertDeleteRows;
import rjc.table.data.TableData;
import rjc.table.undo.IUndoCommand;
import rjc.table.view.TableView;
import rjc.table.view.axis.TableAxis;
import rjc.table.view.axis.TableAxis.RemovedRun;

/*************************************************************************************************/
/************** Undoable command for deleting arbitrary columns or rows in table-data ************/
/*************************************************************************************************/

/**
 * Undoable command for deleting an arbitrary set of columns or rows from a table data model.
 * <p>
 * Indexes are grouped into the fewest possible contiguous runs, each resolved with a single call
 * to {@link IDataInsertDeleteColumns#deleteColumns} or {@link IDataInsertDeleteRows#deleteRows}.
 * Deletion is applied high-to-low so that lower run indexes remain valid throughout. For each
 * run, axis view-to-data mapping entries and nominal sizes are both captured and shifted
 * <em>before</em> the data deletion so that view reordering and custom widths/heights remain
 * correctly aligned with data indexes throughout. Undo re-inserts runs in the reverse order
 * (low-to-high), restoring data, sizes, and mapping to their original state.
 *
 * @see IUndoCommand
 * @see IDataInsertDeleteColumns
 * @see IDataInsertDeleteRows
 */
public class CommandDeleteIndexes implements IUndoCommand
{
  private final TableData      m_data;        // data model on which deletions are performed
  private final Orientation    m_orientation; // HORIZONTAL for columns, VERTICAL for rows
  private final int[][]        m_runs;        // [startIndex, count] per run, high-to-low
  private final List<Object>[] m_deletedData; // data captured per run during redo; used by undo
  private List<AxisSnapshot>   m_snapshots;   // per-axis state captured by the most recent deletion
  private final int            m_totalCount;  // total number of columns or rows deleted
  private String               m_text;        // lazily constructed description for undo/redo UI

  // snapshots identify an axis without keeping its owner alive
  private record AxisSnapshot( WeakReference<TableAxis> reference, RemovedRun[] runs )
  {
  }

  /***************************************** constructor *****************************************/
  /**
   * Creates and immediately executes a delete command for the specified data-indexes.
   * <p>
   * Indexes are grouped into contiguous runs, and deleted from highest to lowest to preserve
   * index validity throughout the operation. Axis nominal sizes are captured and shifted in
   * lock-step with each data deletion so that custom column/row sizes remain correctly aligned
   * after the operation and after undo.
   *
   * @param view        the table view providing axis and data access
   * @param orientation {@code HORIZONTAL} to delete columns, {@code VERTICAL} to delete rows
   * @param dataIndexes non-null, non-empty array of data-indexes to delete
   */
  @SuppressWarnings( "unchecked" )
  public CommandDeleteIndexes( TableView view, Orientation orientation, int[] dataIndexes )
  {
    // retain the model and delete indexes independently of the initiating view
    m_data = view.getData();
    m_orientation = orientation;

    // build contiguous runs in descending order (deletion order)
    int[] sortedIndexes = dataIndexes.clone();
    Arrays.sort( sortedIndexes );
    int count = orientation == Orientation.HORIZONTAL ? m_data.getColumnCount() : m_data.getRowCount();
    int previous = -1;
    for ( int index : sortedIndexes )
    {
      if ( index <= previous || index >= count )
        throw new IllegalArgumentException( "Invalid or duplicate delete index: " + index );
      previous = index;
    }
    m_runs = buildRuns( sortedIndexes );
    m_deletedData = new List[m_runs.length];
    m_totalCount = dataIndexes.length;

    redo();
  }

  /******************************************** redo *********************************************/
  /**
   * Executes the deletion, removing runs from highest to lowest data index.
   * Axis mapping and sizes are captured and shifted before each data deletion.
   * The captured data is stored for use by {@link #undo()}.
   */
  @Override
  public void redo()
  {
    // use the axes participating now, including views opened since the previous execution
    var axes = TableView.getAxesForData( m_data, m_orientation );
    var snapshots = new ArrayList<AxisSnapshot>( axes.size() );
    for ( TableAxis axis : axes )
      snapshots.add( new AxisSnapshot( new WeakReference<>( axis ), new RemovedRun[m_runs.length] ) );

    BiFunction<Integer, Integer, List<Object>> delete = m_orientation == Orientation.HORIZONTAL
        ? ( (IDataInsertDeleteColumns) m_data )::deleteColumns
        : ( (IDataInsertDeleteRows) m_data )::deleteRows;

    // shift and capture each axis before the model count shrinks
    for ( int i = 0; i < m_runs.length; i++ )
    {
      int start = m_runs[i][0];
      int count = m_runs[i][1];
      int countBeforeDelete = getCount();
      for ( int j = 0; j < axes.size(); j++ )
        snapshots.get( j ).runs()[i] = axes.get( j ).removeRun( start, count );

      List<Object> deleted;
      try
      {
        deleted = delete.apply( start, count );
      }
      catch ( RuntimeException failure )
      {
        // a rejected run can only be restored when its model slots are still present
        if ( getCount() == countBeforeDelete )
        {
          try
          {
            rollbackDeletion( axes, snapshots, i );
          }
          catch ( RuntimeException rollbackFailure )
          {
            if ( failure != rollbackFailure )
              failure.addSuppressed( rollbackFailure );
          }
        }
        throw failure;
      }
      if ( deleted == null )
      {
        rollbackDeletion( axes, snapshots, i );
        throw new IllegalStateException( "Could not delete table data" );
      }
      if ( deleted.size() != count )
        throw new IllegalStateException( "Could not retain deleted table data for undo" );
      m_deletedData[i] = new ArrayList<>( deleted );
    }
    m_snapshots = snapshots;
    m_data.signalTableChanged();
  }

  /******************************************** undo *********************************************/
  /**
   * Reverses the deletion by re-inserting all runs from lowest to highest data index,
   * restoring the exact data, sizes, and index mapping that existed before {@link #redo()}.
   */
  @Override
  public void undo()
  {
    // match snapshots by axis identity and leave new views without a saved state
    var axes = TableView.getAxesForData( m_data, m_orientation );
    var saved = new IdentityHashMap<TableAxis, RemovedRun[]>();
    for ( AxisSnapshot snapshot : m_snapshots )
    {
      TableAxis axis = snapshot.reference().get();
      if ( axis != null && !axis.isDisposed() )
        saved.put( axis, snapshot.runs() );
    }

    // restore the data first so axes can use the model's increased count
    for ( int i = m_runs.length - 1; i >= 0; i-- )
    {
      int start = m_runs[i][0];
      int count = m_runs[i][1];
      int countBeforeInsert = getCount();
      try
      {
        if ( !tryInsertData( i ) )
          throw new IllegalStateException( "Could not restore deleted table data" );
      }
      catch ( RuntimeException failure )
      {
        // remove only the earlier restorations if the rejected run did not add model records
        if ( getCount() == countBeforeInsert )
        {
          try
          {
            rollbackUndo( axes, i );
          }
          catch ( RuntimeException rollbackFailure )
          {
            if ( failure != rollbackFailure )
              failure.addSuppressed( rollbackFailure );
          }
        }
        throw failure;
      }
      for ( TableAxis axis : axes )
      {
        RemovedRun[] runs = saved.get( axis );
        axis.insertRun( start, count, runs == null ? null : runs[i] );
      }
    }
    m_data.signalTableChanged();
  }

  /***************************************** rollbackUndo ****************************************/
  private void rollbackUndo( List<TableAxis> axes, int rejectedRun )
  {
    // remove the restored runs from highest to lowest to recover the executed deletion
    for ( int i = rejectedRun + 1; i < m_runs.length; i++ )
    {
      int start = m_runs[i][0];
      int count = m_runs[i][1];
      for ( TableAxis axis : axes )
        axis.removeRun( start, count );
      var deleted = m_orientation == Orientation.HORIZONTAL
          ? ( (IDataInsertDeleteColumns) m_data ).deleteColumns( start, count )
          : ( (IDataInsertDeleteRows) m_data ).deleteRows( start, count );
      if ( deleted == null || deleted.size() != count )
        throw new IllegalStateException( "Could not roll back partially restored table data" );
    }
    m_data.signalTableChanged();
  }

  /*************************************** rollbackDeletion **************************************/
  private void rollbackDeletion( List<TableAxis> axes, List<AxisSnapshot> snapshots, int run )
  {
    // the rejected run still has its model slots, while earlier runs need their data restored first
    restoreAxes( axes, snapshots, run );
    for ( int i = run - 1; i >= 0; i-- )
    {
      insertData( i );
      restoreAxes( axes, snapshots, i );
    }
    m_data.signalTableChanged();
  }

  /***************************************** restoreAxes *****************************************/
  private void restoreAxes( List<TableAxis> axes, List<AxisSnapshot> snapshots, int run )
  {
    // rollback uses the snapshots from the current deletion attempt
    for ( int j = 0; j < axes.size(); j++ )
      axes.get( j ).insertRun( m_runs[run][0], m_runs[run][1], snapshots.get( j ).runs()[run] );
  }

  /******************************************* getCount ******************************************/
  private int getCount()
  {
    // read the model count for the affected orientation
    return m_orientation == Orientation.HORIZONTAL ? m_data.getColumnCount() : m_data.getRowCount();
  }

  /****************************************** insertData *****************************************/
  private void insertData( int run )
  {
    // a failed compensation means the model could not reverse an accepted run
    if ( !tryInsertData( run ) )
      throw new IllegalStateException( "Could not roll back deleted table data" );
  }

  /**************************************** tryInsertData ****************************************/
  private boolean tryInsertData( int run )
  {
    // pass the saved model objects back to the same data slots
    int start = m_runs[run][0];
    return m_orientation == Orientation.HORIZONTAL
        ? ( (IDataInsertDeleteColumns) m_data ).insertColumns( start, m_deletedData[run] )
        : ( (IDataInsertDeleteRows) m_data ).insertRows( start, m_deletedData[run] );
  }

  /******************************************** text *********************************************/
  /**
   * Returns a concise description of this command for the undo/redo UI.
   *
   * @return command description, e.g. {@code "Delete 3 columns"} or {@code "Delete 1 row"}
   */
  @Override
  public String text()
  {
    if ( m_text == null )
    {
      // lazily build description from orientation and total count
      String noun = m_orientation == Orientation.HORIZONTAL ? ( m_totalCount == 1 ? "column" : "columns" )
          : ( m_totalCount == 1 ? "row" : "rows" );
      m_text = "Delete " + m_totalCount + " " + noun;
    }
    return m_text;
  }

  /******************************************* isValid *******************************************/
  /**
   * Indicates whether this command has work to perform.
   *
   * @return {@code true} if at least one index was targeted for deletion
   */
  @Override
  public boolean isValid()
  {
    return m_totalCount > 0;
  }

  /****************************************** buildRuns ******************************************/
  /**
   * Groups a sorted array of data indexes into contiguous runs, returned in descending order.
   * <p>
   * For example, {@code [2, 3, 4, 7, 9, 10]} produces
   * {@code [[9,2], [7,1], [2,3]]} (start-index and count per run, highest first).
   *
   * @param sortedIndexes ascending-sorted, duplicate-free array of data indexes
   * @return two-dimensional array where each element is {@code [startIndex, count]},
   *         ordered from highest to lowest start index
   */
  private int[][] buildRuns( int[] sortedIndexes )
  {
    if ( sortedIndexes.length == 0 )
      return new int[0][];

    var runs = new ArrayList<int[]>();
    runs.add( new int[] { sortedIndexes[0], 1 } );

    for ( int i = 1; i < sortedIndexes.length; i++ )
    {
      int[] current = runs.getLast();
      if ( sortedIndexes[i] == current[0] + current[1] )
        current[1]++; // extend current run
      else
        runs.add( new int[] { sortedIndexes[i], 1 } ); // start new run
    }

    // reverse so index 0 holds the highest run (deletion order)
    Collections.reverse( runs );
    return runs.toArray( int[][]::new );
  }

}