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

package rjc.table.view.action;

import java.util.BitSet;
import java.util.regex.PatternSyntaxException;

import rjc.table.data.TableData;
import rjc.table.signal.ObservableStatus.Level;
import rjc.table.undo.commands.CommandClearFilter;
import rjc.table.undo.commands.CommandFilter;
import rjc.table.view.TableView;
import rjc.table.view.axis.FilterCondition;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/************************ Filter table-view columns/rows via undo command ************************/
/*************************************************************************************************/

/**
 * Provides text-based filtering for table-view columns and rows with undo support.
 * Applying a condition checks visible items. Clearing conditions recalculates visibility
 * using the remaining groups and the current cell values.
 */
public class Filter
{
  /************************************* columnTextContains **************************************/
  /**
   * Filters rows by hiding those where the specified column's text does not contain the given text.
   *
   * @param view          the table view to filter
   * @param viewIndex     the view index of the column to filter by
   * @param text          the text to search for
   * @param caseSensitive whether the search should be case-sensitive
   */
  public static void columnTextContains( TableView view, int viewIndex, String text, boolean caseSensitive )
  {
    // apply the literal substring condition unless the submission is empty
    if ( !text.isEmpty() )
      apply( view, view.getColumnsAxis(), viewIndex, FilterCondition.contains( text, caseSensitive ) );
  }

  /************************************** columnTextStarts ***************************************/
  /**
   * Filters rows by hiding those where the specified column's text does not start with the given text.
   *
   * @param view          the table view to filter
   * @param viewIndex     the view index of the column to filter by
   * @param text          the text to search for at the start
   * @param caseSensitive whether the search should be case-sensitive
   */
  public static void columnTextStarts( TableView view, int viewIndex, String text, boolean caseSensitive )
  {
    // apply the literal prefix condition unless the submission is empty
    if ( !text.isEmpty() )
      apply( view, view.getColumnsAxis(), viewIndex, FilterCondition.startsWith( text, caseSensitive ) );
  }

  /************************************** columnTextRegex ****************************************/
  /**
   * Filters rows by hiding those where the specified column's text does not match the regex pattern.
   *
   * @param view          the table view to filter
   * @param viewIndex     the view index of the column to filter by
   * @param regex         the regular expression pattern to match
   * @param caseSensitive whether the pattern matching should be case-sensitive
   */
  public static void columnTextRegex( TableView view, int viewIndex, String regex, boolean caseSensitive )
  {
    // compile the regex for this source header and apply it to the opposite axis
    filterRegex( view, view.getColumnsAxis(), viewIndex, regex, caseSensitive );
  }

  /*************************************** rowTextContains ***************************************/
  /**
   * Filters columns by hiding those where the specified row's text does not contain the given text.
   *
   * @param view          the table view to filter
   * @param viewIndex     the view index of the row to filter by
   * @param text          the text to search for
   * @param caseSensitive whether the search should be case-sensitive
   */
  public static void rowTextContains( TableView view, int viewIndex, String text, boolean caseSensitive )
  {
    // apply the literal substring condition unless the submission is empty
    if ( !text.isEmpty() )
      apply( view, view.getRowsAxis(), viewIndex, FilterCondition.contains( text, caseSensitive ) );
  }

  /**************************************** rowTextStarts ****************************************/
  /**
   * Filters columns by hiding those where the specified row's text does not start with the given text.
   *
   * @param view          the table view to filter
   * @param viewIndex     the view index of the row to filter by
   * @param text          the text to search for at the start
   * @param caseSensitive whether the search should be case-sensitive
   */
  public static void rowTextStarts( TableView view, int viewIndex, String text, boolean caseSensitive )
  {
    // apply the literal prefix condition unless the submission is empty
    if ( !text.isEmpty() )
      apply( view, view.getRowsAxis(), viewIndex, FilterCondition.startsWith( text, caseSensitive ) );
  }

  /**************************************** rowTextRegex *****************************************/
  /**
   * Filters columns by hiding those where the specified row's text does not match the regex pattern.
   *
   * @param view          the table view to filter
   * @param viewIndex     the view index of the row to filter by
   * @param regex         the regular expression pattern to match
   * @param caseSensitive whether the pattern matching should be case-sensitive
   */
  public static void rowTextRegex( TableView view, int viewIndex, String regex, boolean caseSensitive )
  {
    // compile the regex for this source header and apply it to the opposite axis
    filterRegex( view, view.getRowsAxis(), viewIndex, regex, caseSensitive );
  }

  /***************************************** filterRegex *****************************************/
  private static void filterRegex( TableView view, TableAxis source, int viewIndex, String regex,
      boolean caseSensitive )
  {
    // reject invalid syntax before any model reads, criteria changes or history updates
    if ( view.isDisposed() || regex.isEmpty() || source.getDataIndex( viewIndex ) < 0 )
      return;

    FilterCondition condition;
    try
    {
      condition = FilterCondition.regex( regex, caseSensitive );
    }
    catch ( PatternSyntaxException exception )
    {
      var status = view.getStatus();
      if ( status != null )
        status.update( Level.ERROR, "Invalid regex pattern: " + regex );
      return;
    }

    apply( view, source, viewIndex, condition );
  }

  /******************************************** apply ********************************************/
  private static void apply( TableView view, TableAxis source, int viewIndex, FilterCondition condition )
  {
    // prepare visibility changes for currently visible candidates before applying the condition
    int header = source.getDataIndex( viewIndex );
    if ( view.isDisposed() || header < 0 )
      return;

    boolean filterRows = source == view.getColumnsAxis();
    var target = filterRows ? view.getRowsAxis() : view.getColumnsAxis();
    var data = view.getData();
    var changes = new BitSet();
    var evaluator = condition.forScan();
    int checked = 0;

    // an empty visible axis still receives a history entry for the new condition
    int candidate = target.getFirstVisible();
    while ( candidate >= 0 )
    {
      int dataIndex = target.getDataIndex( candidate );
      if ( !evaluator.matches( cellValue( data, filterRows, header, dataIndex ) ) )
        changes.set( dataIndex );
      checked++;

      int next = target.getNextVisible( candidate );
      if ( next <= candidate )
        break;
      candidate = next;
    }

    var command = new CommandFilter( view, source, header, condition, changes );
    if ( view.getUndoStack().push( command ) )
    {
      var status = view.getStatus();
      if ( status != null )
        status.update( Level.INFO, ( checked - changes.cardinality() ) + " of " + checked + " records found" );
    }
  }

  /*************************************** clearColumnFilter *************************************/
  public static boolean clearColumnFilter( TableView view, int viewColumn )
  {
    // remove the conditions on this column and recalculate row visibility
    return clearHeader( view, view.getColumnsAxis(), viewColumn );
  }

  /**************************************** clearRowFilter ***************************************/
  public static boolean clearRowFilter( TableView view, int viewRow )
  {
    // remove the conditions on this row and recalculate column visibility
    return clearHeader( view, view.getRowsAxis(), viewRow );
  }

  /************************************** clearColumnFilters *************************************/
  public static boolean clearColumnFilters( TableView view )
  {
    // clear all column-header groups in one command
    return clear( view, view.getColumnsAxis(), TableAxis.INVALID );
  }

  /**************************************** clearRowFilters **************************************/
  public static boolean clearRowFilters( TableView view )
  {
    // clear all row-header groups in one command
    return clear( view, view.getRowsAxis(), TableAxis.INVALID );
  }

  /**************************************** clearAllFilters **************************************/
  public static boolean clearAllFilters( TableView view )
  {
    // clear both directions in one command
    return clear( view, null, TableAxis.INVALID );
  }

  /****************************************** clearHeader ****************************************/
  private static boolean clearHeader( TableView view, TableAxis source, int viewIndex )
  {
    // map the clicked header independently of the current selection
    int header = source.getDataIndex( viewIndex );
    return header >= 0 && clear( view, source, header );
  }

  /******************************************** clear ********************************************/
  private static boolean clear( TableView view, TableAxis source, int header )
  {
    // prepare every affected direction before detaching either set of groups
    if ( view.isDisposed() )
      return false;

    var columns = view.getColumnsAxis();
    var rows = view.getRowsAxis();
    var data = view.getData();
    BitSet columnChanges = source == columns ? new BitSet()
        : visibilityAfterClear( data, rows, columns, false, header );
    BitSet rowChanges = source == rows ? new BitSet() : visibilityAfterClear( data, columns, rows, true, header );
    return view.getUndoStack().push( new CommandClearFilter( view, source, header, columnChanges, rowChanges ) );
  }

  /************************************** visibilityAfterClear ***********************************/
  private static BitSet visibilityAfterClear( TableData data, TableAxis source, TableAxis target, boolean filterRows,
      int header )
  {
    // leave visibility alone unless the clear removes an active group in this direction
    var changes = new BitSet();
    boolean clearAll = header == TableAxis.INVALID;
    if ( clearAll ? !source.hasFilters() : !source.hasFilter( header ) )
      return changes;

    // reuse the remaining group evaluators and one cell reader throughout this scan
    var scan = !clearAll && source.hasOtherFilters( header )
        ? source.prepareFilterScan( header, ( key, candidate ) -> cellValue( data, filterRows, key, candidate ) )
        : null;
    for ( int index = 0; index < target.getCount(); index++ )
    {
      if ( target.isManuallyHidden( index ) )
        continue;
      boolean visible = scan == null || scan.test( index );
      if ( visible != ( target.getNominalSize( index ) > 0 ) )
        changes.set( index );
    }
    return changes;
  }

  /****************************************** cellValue ******************************************/
  private static Object cellValue( TableData data, boolean filterRows, int header, int candidate )
  {
    // source column headers test rows and source row headers test columns
    return filterRows ? data.getValue( header, candidate ) : data.getValue( candidate, header );
  }

}
