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

package rjc.table.view.cursor;

import javafx.geometry.Orientation;
import javafx.scene.shape.Line;
import javafx.scene.shape.StrokeLineCap;
import rjc.table.HashSetInt;
import rjc.table.Utils;
import rjc.table.data.IDataSwapColumns;
import rjc.table.data.IDataSwapRows;
import rjc.table.undo.IUndoCommand;
import rjc.table.undo.commands.CommandReorderData;
import rjc.table.undo.commands.CommandReorderView;
import rjc.table.view.Colours;
import rjc.table.view.TableView;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/*************** Abstract cursor for reordering table-view or data columns & rows ****************/
/*************************************************************************************************/

abstract public class AbstractReorderCursor extends AbstractCursor
{
  private static final int LINE_WIDTH = 5;
  protected final Line     m_line;        // insertion marker for this reorder cursor
  private HashSetInt       m_selected;    // columns or rows to be moved
  private int              m_pos;         // column or row axis position for reordering

  /**************************************** constructor ******************************************/
  public AbstractReorderCursor( String imageFile, int xHotspot, int yHotspot )
  {
    // construct reorder cursor
    super( imageFile, xHotspot, yHotspot );

    // initialise line
    m_line = new Line();
    m_line.setStrokeLineCap( StrokeLineCap.BUTT );
    m_line.setStrokeWidth( LINE_WIDTH );
    m_line.setStroke( Colours.REORDER_LINE );
  }

  /*************************************** startHorizontal ***************************************/
  protected void startHorizontal()
  {
    // prepare line length
    m_line.setStartY( 0.0 );
    m_line.setEndY( Math.min( m_view.getCanvas().getHeight(), m_view.getTableHeight() ) );

    m_selected = m_view.getSelection().getSelectedColumns();
    if ( m_selected == null || m_view.getSelection().areAllVisibleColumnsSelected() )
      return; // cannot reorder all columns

    m_view.getSelection().clear();
    m_view.getSelection().selectColumns( m_selected );

    // start reordering
    m_view.add( m_line );
    dragHorizontal( m_x );
  }

  /**************************************** startVertical ****************************************/
  protected void startVertical()
  {
    // prepare the marker and capture the rows to reorder
    prepareVerticalMarker( m_view );
    m_selected = m_view.getSelection().getSelectedRows();
    if ( m_selected == null || m_view.getSelection().areAllVisibleRowsSelected() )
      return; // cannot reorder all rows

    m_view.getSelection().clear();
    m_view.getSelection().selectRows( m_selected );

    // start reordering
    m_view.add( m_line );
    dragVertical( m_y );
  }

  /************************************ prepareVerticalMarker ************************************/
  protected void prepareVerticalMarker( TableView view )
  {
    // extend the marker across the visible table width
    m_line.setStartX( 0.0 );
    m_line.setEndX( Math.min( view.getCanvas().getWidth(), view.getTableWidth() ) );
  }

  /*************************************** dragHorizontal ****************************************/
  protected void dragHorizontal( int coordinate )
  {
    // if reordering not started, exit immediately
    if ( !m_view.contains( m_line ) )
      return;

    // horizontal reordering so position line at nearest column edge
    int column = Utils.clamp( m_view.getColumnIndex( coordinate ), TableAxis.FIRSTCELL,
        m_view.getData().getColumnCount() - 1 );
    double xs = m_view.getColumnStartX( column );
    double xe = m_view.getColumnStartX( column + 1 );
    m_pos = coordinate - xs < xe - coordinate ? column : column + 1;
    double x = coordinate - xs < xe - coordinate ? xs : xe;

    // check x is on visible edge
    if ( x > m_view.getCanvas().getWidth() )
    {
      m_pos = m_view.getColumnIndex( (int) m_view.getCanvas().getWidth() );
      x = m_view.getColumnStartX( m_pos );
    }
    if ( x < m_view.getHeaderWidth() )
    {
      m_pos = m_view.getColumnIndex( m_view.getHeaderWidth() );
      x = m_view.getColumnStartX( m_pos + 1 );
    }

    // place line on column edge
    m_line.setStartX( x );
    m_line.setEndX( x );
  }

  /**************************************** dragVertical *****************************************/
  protected void dragVertical( int coordinate )
  {
    // if reordering not started, exit immediately
    if ( !m_view.contains( m_line ) )
      return;

    // vertical reordering so position line at nearest row edge
    int row = Utils.clamp( m_view.getRowIndex( coordinate ), TableAxis.FIRSTCELL, m_view.getData().getRowCount() - 1 );
    double ys = m_view.getRowStartY( row );
    double ye = m_view.getRowStartY( row + 1 );
    m_pos = coordinate - ys < ye - coordinate ? row : row + 1;
    double y = coordinate - ys < ye - coordinate ? ys : ye;

    // check y is on visible edge
    if ( y > m_view.getCanvas().getHeight() )
    {
      m_pos = m_view.getRowIndex( (int) m_view.getCanvas().getHeight() );
      y = m_view.getRowStartY( m_pos );
    }
    if ( y < m_view.getHeaderHeight() )
    {
      m_pos = m_view.getRowIndex( m_view.getHeaderHeight() );
      y = m_view.getRowStartY( m_pos + 1 );
    }

    // place line on row edge
    m_line.setStartY( y );
    m_line.setEndY( y );
  }

  /***************************************** removeMarker ****************************************/
  void removeMarker( TableView view )
  {
    // a shared cursor's insertion line must not retain the retired view as its parent
    view.remove( m_line );
  }

  /********************************************* end *********************************************/
  protected void end()
  {
    // finish the reorder only if this view still owns the insertion marker
    if ( !m_view.contains( m_line ) )
      return;

    // move selected columns or rows to new position via command
    m_view.remove( m_line );
    Orientation orientation = m_line.getStartX() == m_line.getEndX() ? Orientation.HORIZONTAL : Orientation.VERTICAL;

    // translate both the selection and drop boundary for a data-level move
    boolean columns = orientation == Orientation.HORIZONTAL;
    var data = m_view.getData();
    TableAxis axis = columns ? m_view.getColumnsAxis() : m_view.getRowsAxis();
    boolean reorderData = columns ? data instanceof IDataSwapColumns : data instanceof IDataSwapRows;
    int boundary = Utils.clamp( m_pos, 0, axis.getCount() );
    IUndoCommand command;
    int start;
    if ( reorderData )
    {
      var selectedData = new HashSetInt( m_selected.size() );
      for ( int index : axis.getDataIndexes( m_selected ) )
        selectedData.add( index );
      int dataBoundary = boundary == axis.getCount() ? boundary : axis.getDataIndex( boundary );
      start = dataBoundary - countBefore( selectedData, dataBoundary );
      command = new CommandReorderData( data, orientation, selectedData, dataBoundary );
    }
    else
    {
      start = boundary - countBefore( m_selected, boundary );
      command = new CommandReorderView( m_view, axis, m_selected, boundary );
    }

    // select the moved records at their new view positions
    if ( !m_view.getUndoStack().push( command ) )
      return;
    int end = start + m_selected.size() - 1;
    var moved = new HashSetInt( m_selected.size() );
    if ( reorderData )
    {
      for ( int viewIndex = 0; viewIndex < axis.getCount(); viewIndex++ )
      {
        int dataIndex = axis.getDataIndex( viewIndex );
        if ( dataIndex >= start && dataIndex <= end )
          moved.add( viewIndex );
      }
    }
    else
      for ( int index = start; index <= end; index++ )
        moved.add( index );

    var positions = moved.toSortedArray();
    m_view.getSelection().clear();
    if ( columns )
    {
      m_view.getSelection().selectColumns( moved );
      m_view.getFocusCell().setColumn( positions[0] );
      m_view.getSelectCell().setColumn( positions[positions.length - 1] );
    }
    else
    {
      m_view.getSelection().selectRows( moved );
      m_view.getFocusCell().setRow( positions[0] );
      m_view.getSelectCell().setRow( positions[positions.length - 1] );
    }

    m_view.redraw();
  }

  /***************************************** countBefore *****************************************/
  public static int countBefore( HashSetInt set, int position )
  {
    // count set entries with value lower than position
    int count = 0;
    var iter = set.iterator();
    while ( iter.hasNext() )
      if ( iter.next() < position )
        count++;

    return count;
  }
}
