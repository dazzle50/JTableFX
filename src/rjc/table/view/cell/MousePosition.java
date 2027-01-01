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

package rjc.table.view.cell;

import javafx.application.Platform;
import rjc.table.signal.ObservablePosition;
import rjc.table.view.TableView;
import rjc.table.view.axis.TableAxis;
import rjc.table.view.cursor.Cursors;

/*************************************************************************************************/
/********************** Observable table-view cell position from mouse x-y ***********************/
/*************************************************************************************************/

/**
 * Tracks the table-view cell column and row indices that correspond to the current mouse
 * x-y pixel coordinates, invalidating and re-validating the cached cell boundaries as the
 * mouse moves. Also updates the view cursor to reflect the current hover region (corner,
 * column header, row header, or body cells) and whether a resize or reorder operation is
 * being indicated.
 *
 * <p>
 * Direct calls to {@link #setPosition(int, int)} are prohibited; use
 * {@link #setXY(int, int, boolean)}, {@link #refreshXY(int, int, boolean)} or {@link #setInvalid()}
 * instead. Cached hit testing is suitable for ordinary movement; use {@code refreshXY()} when
 * layout may have changed beneath a stationary pointer.
 * </p>
 *
 * <p>
 * Coordinates use view-local layout pixels, not screen/device pixels. Region classification uses
 * table content and header extents; it does not exclude scrollbars or other positions outside the
 * canvas viewport. Callers opening table menus must perform that canvas check separately. Use on
 * the JavaFX Application Thread.
 * </p>
 *
 * @see ObservablePosition
 * @see TableView
 */
public class MousePosition extends ObservablePosition
{
  private TableView        m_view;                       // associated table-view

  private int              m_x;                          // latest event mouse x coordinate
  private int              m_y;                          // latest event mouse y coordinate
  private int              m_cellXstart;                 // current mouse cell X start
  private int              m_cellXend;                   // current mouse cell X end
  private int              m_cellYstart;                 // current mouse cell Y start
  private int              m_cellYend;                   // current mouse cell Y end

  final static private int PROXIMITY = 4;                // used to distinguish resize from reorder

  final static private int HEADER    = TableAxis.HEADER;
  final static private int BEFORE    = TableAxis.BEFORE;
  final static private int AFTER     = TableAxis.AFTER;
  final static private int INVALID   = TableAxis.INVALID;

  /**************************************** constructor ******************************************/
  /**
   * Constructs a {@code MousePosition} bound to the specified table view.
   *
   * @param view the {@link TableView} whose mouse position this instance tracks; must not be null
   */
  public MousePosition( TableView view )
  {
    // construct
    m_view = view;
  }

  /***************************************** setPosition *****************************************/
  /**
   * Unsupported operation — direct position assignment is prohibited for this class.
   *
   * <p>
   * Use {@link #setXY(int, int, boolean)} to update from mouse coordinates, or
   * {@link #setInvalid()} to mark the position as invalid.
   * </p>
   *
   * @param columnIndex ignored
   * @param rowIndex    ignored
   * @throws UnsupportedOperationException always
   */
  @Override
  public void setPosition( int columnIndex, int rowIndex )
  {
    // don't allow direct setting position
    throw new UnsupportedOperationException( "Use setXY() or setInvalid() instead" );
  }

  /***************************************** setInvalid ******************************************/
  /**
   * Invalidates cached cell boundaries and sets stored mouse coordinates and cell indexes to
   * {@link TableAxis#INVALID}. Notifies position observers only if the row or column index changes.
   * Does not directly update the view cursor.
   */
  public void setInvalid()
  {
    // set position index to invalid
    m_cellXend = INVALID;
    m_cellYend = INVALID;
    m_x = INVALID;
    m_y = INVALID;
    super.setPosition( INVALID, INVALID );
  }

  /************************************* revalidatePosition **************************************/
  /**
   * Schedules a re-evaluation of the current mouse cell position on the JavaFX Application
   * Thread without updating the view cursor. Invalidates cached boundaries immediately; the queued
   * callback reads the latest stored x-y coordinates when it runs, rather than capturing a snapshot.
   *
   * <p>
   * Call this after a structural change (e.g. column/row resize or scroll) that may have
   * moved the cell boundaries beneath the stationary mouse pointer. Use
   * {@link #refreshXY(int, int, boolean)} for an immediate fresh calculation.
   * </p>
   */
  public void revalidatePosition()
  {
    // re-check mouse cell position
    m_cellXend = INVALID;
    m_cellYend = INVALID;
    Platform.runLater( () -> setXY( m_x, m_y, false ) );
  }

  /************************************ revalidateCursor *****************************************/
  /**
   * Schedules a re-evaluation of the current mouse cell position <em>and</em> the view cursor
   * on the JavaFX Application Thread. Invalidates cached boundaries immediately; the queued callback
   * uses the latest stored x-y coordinates when it runs.
   *
   * <p>
   * Use in preference to {@link #revalidatePosition()} when the cursor appearance may also
   * have been invalidated, e.g. after a selection change.
   * </p>
   */
  public void revalidateCursor()
  {
    // re-check mouse cell position and cursor
    m_cellXend = INVALID;
    m_cellYend = INVALID;
    Platform.runLater( () -> setXY( m_x, m_y, true ) );
  }

  /******************************************** setXY ********************************************/
  /**
   * Updates the tracked cell position from the given mouse pixel coordinates, recomputing
   * column and row indices only when the mouse has moved outside the currently cached cell
   * boundaries. Optionally refreshes the view cursor to reflect the new hover region.
   * Position observers are notified synchronously if the row or column index changes.
   *
   * <p>
   * When recalculated, negative coordinates map to {@link TableAxis#BEFORE}; header coordinates map to
   * {@link TableAxis#HEADER}; coordinates at or beyond the corresponding content extent map to
   * {@link TableAxis#AFTER}. These classifications are independent of the canvas viewport.
   * </p>
   *
   * @param x            the mouse x coordinate in view-local pixels
   * @param y            the mouse y coordinate in view-local pixels
   * @param updateCursor {@code true} to invoke {@link #setCursor()} after updating the position
   */
  public void setXY( int x, int y, boolean updateCursor )
  {
    // queued revalidation must not inspect a retired view
    if ( m_view.isDisposed() )
      return;

    // determine mouse cell position
    m_x = x;
    m_y = y;

    // check if mouse moved outside current column
    int viewColumn = getColumn();
    int width = m_view.getTableWidth();
    int header = m_view.getHeaderWidth();

    if ( m_x < m_cellXstart || m_x >= m_cellXend )
    {
      if ( m_x < 0 )
      {
        m_cellXstart = Integer.MIN_VALUE;
        m_cellXend = 0;
        viewColumn = BEFORE;
      }
      else if ( m_x < header )
      {
        m_cellXstart = 0;
        m_cellXend = header;
        viewColumn = HEADER;
      }
      else if ( m_x >= width )
      {
        m_cellXstart = width;
        m_cellXend = Integer.MAX_VALUE;
        viewColumn = AFTER;
      }
      else
      {
        viewColumn = m_view.getColumnIndex( m_x );
        m_cellXstart = Math.max( m_view.getColumnStartX( viewColumn ), header );
        m_cellXend = m_view.getColumnStartX( viewColumn + 1 );
      }
    }

    // check if mouse moved outside current row
    int viewRow = getRow();
    int height = m_view.getTableHeight();
    header = m_view.getHeaderHeight();

    if ( m_y < m_cellYstart || m_y >= m_cellYend )
    {
      if ( m_y < 0 )
      {
        m_cellYstart = Integer.MIN_VALUE;
        m_cellYend = 0;
        viewRow = BEFORE;
      }
      else if ( m_y < header )
      {
        m_cellYstart = 0;
        m_cellYend = header;
        viewRow = HEADER;
      }
      else if ( m_y >= height )
      {
        m_cellYstart = height;
        m_cellYend = Integer.MAX_VALUE;
        viewRow = AFTER;
      }
      else
      {
        viewRow = m_view.getRowIndex( m_y );
        m_cellYstart = Math.max( m_view.getRowStartY( viewRow ), header );
        m_cellYend = m_view.getRowStartY( viewRow + 1 );
      }
    }

    // set mouse updated position
    super.setPosition( viewColumn, viewRow );

    // update the mouse cursor if requested
    if ( updateCursor )
      setCursor();
  }

  /****************************************** refreshXY ******************************************/
  /**
   * Resets cached cell upper bounds to {@link TableAxis#INVALID} and immediately delegates to
   * {@link #setXY(int, int, boolean)}. For nonnegative coordinates, forces current-layout hit testing
   * even when the pointer remains within its old cached cell. Position notifications still depend
   * on the resulting indexes changing.
   *
   * @param x            the mouse x coordinate in view-local layout pixels
   * @param y            the mouse y coordinate in view-local layout pixels
   * @param updateCursor true to refresh the hover cursor after updating the position
   */
  public void refreshXY( int x, int y, boolean updateCursor )
  {
    // bypass cached boundaries after layout or data changes beneath a stationary pointer
    m_cellXend = INVALID;
    m_cellYend = INVALID;
    setXY( x, y, updateCursor );
  }

  /****************************************** setCursor ******************************************/
  /**
   * Determines and applies the appropriate view cursor for the current mouse position.
   * Uses stored pixel coordinates and cached cell edges; it does not independently validate
   * whether the position lies on the canvas.
   *
   * <p>
   * Cursor selection precedence:
   * </p>
   * <ol>
   * <li>If the scene already shows a {@link Cursors#WAIT} cursor, no change is made.</li>
   * <li>Header corner cell → {@link Cursors#CORNER_CELL}.</li>
   * <li>At or beyond the content's right or bottom edge → {@link Cursors#DEFAULT}.</li>
   * <li>Column header — near a resizable edge → {@link Cursors#COLUMNS_RESIZE};
   * selected column → {@link Cursors#COLUMNS_REORDER};
   * otherwise → {@link Cursors#COLUMNS_HOVER}.</li>
   * <li>Row header — near a resizable edge → {@link Cursors#ROWS_RESIZE};
   * selected row → {@link Cursors#ROWS_REORDER};
   * otherwise → {@link Cursors#ROWS_HOVER}.</li>
   * <li>Table body → {@link Cursors#CELLS_HOVER}.</li>
   * </ol>
   */
  private void setCursor()
  {
    // if scene has wait cursor, do nothing
    var scene = m_view.getScene();
    if ( scene != null && scene.getCursor() == Cursors.WAIT )
      return;

    // if over table headers corner, set cursor to default
    int column = getColumn();
    int row = getRow();

    int headerHeight = m_view.getHeaderHeight();
    int headerWidth = m_view.getHeaderWidth();

    // if header corner cell
    if ( m_x < headerWidth && m_y < headerHeight )
    {
      m_view.setCursor( Cursors.CORNER_CELL );
      return;
    }

    // if beyond table cells, set cursor to default
    if ( m_x >= m_view.getTableWidth() || m_y >= m_view.getTableHeight() )
    {
      m_view.setCursor( Cursors.DEFAULT );
      return;
    }

    // if over column header, check if resize, move, or select
    if ( m_y < headerHeight )
    {
      // if near column edge, set cursor to resize
      if ( m_x > headerWidth + PROXIMITY )
        if ( ( m_x - m_cellXstart <= PROXIMITY && m_view.isColumnResizable( column - 1 ) )
            || ( m_cellXend - m_x <= PROXIMITY && m_view.isColumnResizable( column ) ) )
        {
          m_view.setCursor( Cursors.COLUMNS_RESIZE );
          return;
        }

      // if column is selected, set cursor to move
      if ( m_view.getSelection().isColumnSelected( column ) )
      {
        m_view.setCursor( Cursors.COLUMNS_REORDER );
        return;
      }

      // otherwise, set cursor to down-arrow for selecting
      m_view.setCursor( Cursors.COLUMNS_HOVER );
      return;
    }

    // if over vertical header, check if resize, move, or select
    if ( m_x < headerWidth )
    {
      // if near row edge, set cursor to resize
      if ( m_y > headerHeight + PROXIMITY )
        if ( ( m_y - m_cellYstart <= PROXIMITY && m_view.isRowResizable( row - 1 ) )
            || ( m_cellYend - m_y <= PROXIMITY && m_view.isRowResizable( row ) ) )
        {
          m_view.setCursor( Cursors.ROWS_RESIZE );
          return;
        }

      // if row is selected, set cursor to move
      if ( m_view.getSelection().isRowSelected( row ) )
      {
        m_view.setCursor( Cursors.ROWS_REORDER );
        return;
      }

      // otherwise, set cursor to right-arrow for selecting
      m_view.setCursor( Cursors.ROWS_HOVER );
      return;
    }

    // mouse over table body cells
    m_view.setCursor( Cursors.CELLS_HOVER );
  }

}
