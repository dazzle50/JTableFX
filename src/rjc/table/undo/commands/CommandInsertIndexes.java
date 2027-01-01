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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javafx.geometry.Orientation;
import rjc.table.HashSetInt;
import rjc.table.data.IDataInsertDeleteColumns;
import rjc.table.data.IDataInsertDeleteRows;
import rjc.table.data.TableData;
import rjc.table.undo.IUndoCommand;
import rjc.table.view.TableView;
import rjc.table.view.axis.TableAxis;
import rjc.table.view.axis.TableAxis.RemovedRun;

/*************************************************************************************************/
/************** Undoable command for inserting arbitrary columns or rows in table-data ***********/
/*************************************************************************************************/

/**
 * Undoable command for inserting new columns or rows into a table data model.
 * <p>
 * View-based indexes are converted to data-based indexes and grouped into contiguous runs.
 * Insertion is applied high-to-low so that lower run indexes remain valid throughout; each run
 * initially inserts model-default content via a null-element list. Each participating axis is
 * updated <em>after</em> each data insertion, once the data model has updated its count.
 * Undo deletes the inserted runs low-to-high — the stored data indexes remain correct because
 * each low deletion shifts the next inserted row back to its original stored position —
 * removing axis mapping and sizes before each data deletion, mirroring
 * {@link CommandDeleteIndexes#redo()}. Deleted data is retained for the next redo, preserving
 * object identity when the data model returns and reinserts the original objects.
 *
 * @see IUndoCommand
 * @see IDataInsertDeleteColumns
 * @see IDataInsertDeleteRows
 */
public class CommandInsertIndexes implements IUndoCommand
{
  private final TableData      m_data;         // data model on which insertions are performed
  private final Orientation    m_orientation;  // HORIZONTAL for columns, VERTICAL for rows
  private final int[][]        m_runs;         // [startIndex, count] per run, high-to-low
  private final List<Object>[] m_insertedData; // defaults initially, then data captured during undo
  private final int            m_totalCount;   // total number of columns or rows inserted
  private String               m_text;         // lazily constructed description for undo/redo UI

  /***************************************** constructor *****************************************/
  /**
   * Creates and immediately executes an insert command for the specified view-based indexes.
   * <p>
   * View indexes are resolved to data indexes, grouped into contiguous runs, and inserted
   * from highest to lowest to preserve index validity throughout. Each inserted column or row
   * is initialised with model-determined default content.
   *
   * @param view        the table view providing axis and data access
   * @param orientation {@code HORIZONTAL} to insert columns, {@code VERTICAL} to insert rows
   * @param viewIndexes non-null, non-empty set of view-based indexes before which to insert
   */
  @SuppressWarnings( "unchecked" )
  public CommandInsertIndexes( TableView view, Orientation orientation, HashSetInt viewIndexes )
  {
    // resolve the insertion points against the initiating view only
    m_data = view.getData();
    m_orientation = orientation;

    TableAxis axis = orientation == Orientation.HORIZONTAL ? view.getColumnsAxis() : view.getRowsAxis();

    // convert view indexes to sorted data indexes
    int[] viewArray = viewIndexes.toArray();
    int[] raw = new int[viewArray.length];
    int count = axis.getCount();
    for ( int i = 0; i < viewArray.length; i++ )
    {
      if ( viewArray[i] == count ) // adding to end
        raw[i] = count;
      else
      {
        raw[i] = axis.getDataIndex( viewArray[i] );
        if ( raw[i] < 0 )
          throw new IndexOutOfBoundsException( "Invalid insertion view index " + viewArray[i] );
      }
    }
    Arrays.sort( raw );

    // build contiguous runs in descending order (insertion order)
    m_runs = buildRuns( raw );
    m_totalCount = raw.length;

    // request defaults only for the first insertion; undo replaces these lists with actual data
    m_insertedData = new List[m_runs.length];
    for ( int i = 0; i < m_runs.length; i++ )
      m_insertedData[i] = new ArrayList<>( Collections.nCopies( m_runs[i][1], null ) );

    redo();
  }

  /******************************************** redo *********************************************/
  /**
   * Executes the insertion from highest to lowest data index, using default content initially
   * and restoring the data retained by undo on subsequent executions.
   * Axis sizes and mapping are updated after each data insertion.
   */
  @Override
  public void redo()
  {
    // each replay takes a fresh participant snapshot before changing the model
    var axes = TableView.getAxesForData( m_data, m_orientation );

    // insert high to low and only open the axis gaps after the model has updated its count
    for ( int i = 0; i < m_runs.length; i++ )
    {
      // reuse saved objects on redo so references held by other commands remain valid
      int countBeforeInsert = getCount();
      try
      {
        if ( !insertData( i, m_insertedData[i] ) )
          throw new IllegalStateException( "Could not insert table data" );
      }
      catch ( RuntimeException failure )
      {
        // only reverse the earlier runs when the model declined this run before insertion
        if ( getCount() == countBeforeInsert )
        {
          try
          {
            rollbackRedo( axes, i );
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
        axis.insertRun( m_runs[i][0], m_runs[i][1], null );
    }
    m_data.signalTableChanged();
  }

  /***************************************** rollbackRedo ****************************************/
  private void rollbackRedo( List<TableAxis> axes, int rejectedRun )
  {
    // reverse completed insertions from the lowest data index back to the highest
    for ( int i = rejectedRun - 1; i >= 0; i-- )
    {
      for ( TableAxis axis : axes )
        axis.removeRun( m_runs[i][0], m_runs[i][1] );
      List<Object> deleted = deleteData( i );
      if ( deleted == null || deleted.size() != m_runs[i][1] )
        throw new IllegalStateException( "Could not roll back inserted table data" );
    }
    m_data.signalTableChanged();
  }

  /******************************************** undo *********************************************/
  /**
   * Reverses the insertion by deleting all runs from lowest to highest data index.
   * Axis mapping and sizes are removed before each data deletion, mirroring
   * {@link CommandDeleteIndexes#redo()}. The deleted data is retained for the next redo.
   */
  @Override
  public void undo()
  {
    // include views opened since the insertion when removing the inserted items
    var axes = TableView.getAxesForData( m_data, m_orientation );
    var snapshots = new RemovedRun[m_runs.length][axes.size()];
    var retained = m_insertedData.clone();

    // delete runs low-to-high (reverse of m_runs order); stored data indexes remain correct
    // because each low deletion shifts the next inserted entry back to its original position;
    // remove axis mapping and sizes before data deletion to keep alignment throughout
    for ( int i = m_runs.length - 1; i >= 0; i-- )
    {
      int countBeforeDelete = getCount();
      for ( int j = 0; j < axes.size(); j++ )
        snapshots[i][j] = axes.get( j ).removeRun( m_runs[i][0], m_runs[i][1] );

      List<Object> deleted;
      try
      {
        deleted = deleteData( i );
      }
      catch ( RuntimeException failure )
      {
        // a throwing model can be rolled back when it rejected the run before removing its data
        if ( getCount() == countBeforeDelete )
        {
          try
          {
            rollbackUndo( axes, snapshots, retained, i );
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
        rollbackUndo( axes, snapshots, retained, i );
        throw new IllegalStateException( "Could not remove inserted table data" );
      }
      if ( deleted.size() != m_runs[i][1] )
        throw new IllegalStateException( "Could not retain inserted table data for redo" );

      // retain a separate list of the removed objects for the next redo
      retained[i] = new ArrayList<>( deleted );
    }
    System.arraycopy( retained, 0, m_insertedData, 0, retained.length );
    m_data.signalTableChanged();
  }

  /***************************************** rollbackUndo ****************************************/
  private void rollbackUndo( List<TableAxis> axes, RemovedRun[][] snapshots, List<Object>[] retained, int run )
  {
    // the rejected run still has its data, while earlier removals must be restored before their axes
    restoreAxes( axes, snapshots[run], run );
    for ( int i = run + 1; i < m_runs.length; i++ )
    {
      if ( !insertData( i, retained[i] ) )
        throw new IllegalStateException( "Could not roll back removal of inserted table data" );
      restoreAxes( axes, snapshots[i], i );
    }
    m_data.signalTableChanged();
  }

  /******************************************* getCount ******************************************/
  private int getCount()
  {
    // read the model count for the affected orientation
    return m_orientation == Orientation.HORIZONTAL ? m_data.getColumnCount() : m_data.getRowCount();
  }

  /****************************************** insertData *****************************************/
  private boolean insertData( int run, List<Object> records )
  {
    // insert model records once at the saved data boundary
    int start = m_runs[run][0];
    return m_orientation == Orientation.HORIZONTAL
        ? ( (IDataInsertDeleteColumns) m_data ).insertColumns( start, records )
        : ( (IDataInsertDeleteRows) m_data ).insertRows( start, records );
  }

  /****************************************** deleteData *****************************************/
  private List<Object> deleteData( int run )
  {
    // remove the whole run and return its model records
    int start = m_runs[run][0];
    int count = m_runs[run][1];
    return m_orientation == Orientation.HORIZONTAL ? ( (IDataInsertDeleteColumns) m_data ).deleteColumns( start, count )
        : ( (IDataInsertDeleteRows) m_data ).deleteRows( start, count );
  }

  /***************************************** restoreAxes *****************************************/
  private void restoreAxes( List<TableAxis> axes, RemovedRun[] snapshots, int run )
  {
    // use each view's own snapshot when rolling back a rejected undo
    for ( int i = 0; i < axes.size(); i++ )
      axes.get( i ).insertRun( m_runs[run][0], m_runs[run][1], snapshots[i] );
  }

  /******************************************** text *********************************************/
  /**
   * Returns a concise description of this command for the undo/redo UI.
   *
   * @return command description, e.g. {@code "Insert 3 columns"} or {@code "Insert 1 row"}
   */
  @Override
  public String text()
  {
    if ( m_text == null )
    {
      // lazily build description from orientation and total count
      String noun = m_orientation == Orientation.HORIZONTAL ? ( m_totalCount == 1 ? "column" : "columns" )
          : ( m_totalCount == 1 ? "row" : "rows" );
      m_text = "Insert " + m_totalCount + " " + noun;
    }
    return m_text;
  }

  /******************************************* isValid *******************************************/
  /**
   * Indicates whether this command has work to perform.
   *
   * @return {@code true} if at least one index was targeted for insertion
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

    // reverse so index 0 holds the highest run (insertion order)
    Collections.reverse( runs );
    return runs.toArray( int[][]::new );
  }
}