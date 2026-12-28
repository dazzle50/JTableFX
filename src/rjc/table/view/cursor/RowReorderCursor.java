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

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import rjc.table.Utils;
import rjc.table.view.TableView;
import rjc.table.view.TableView.RowDrop;
import rjc.table.view.TableView.RowDropHandler;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/************************** Mouse cursor for reordering table-view rows **************************/
/*************************************************************************************************/

public class RowReorderCursor extends AbstractReorderCursor
{
  private TableView      m_dropView;      // view that owns the custom gesture
  private RowDropHandler m_dropHandler;   // handler captured when the gesture began
  private RowSnapshot    m_dropSelection; // source snapshot captured on press, null if ineligible
  private RowSnapshot    m_preview;       // preview snapshot captured on first drag, null if empty
  private boolean        m_dropDragged;   // whether a primary drag event has arrived
  private int            m_dropY;         // latest pointer position for scroll updates
  private int            m_targetRow;     // visible row whose edge is displayed, or invalid
  private int            m_targetDataRow; // data index of the displayed target
  private boolean        m_afterTarget;   // whether the marker is on the lower edge

  // view rows paired with their data indexes for detecting stale mappings
  private record RowSnapshot( List<Integer> viewRows, int[] dataRows )
  {
  }

  /**************************************** constructor ******************************************/
  public RowReorderCursor( String imageFile, int xHotspot, int yHotspot )
  {
    super( imageFile, xHotspot, yHotspot );
  }

  /**************************************** handlePressed ****************************************/
  @Override
  public void handlePressed( MouseEvent event )
  {
    // start the built-in reorder only while the custom gesture has no owner
    if ( m_dropView != null )
      return;
    extractDetails( event );
    m_view.requestFocus();
    if ( m_button == MouseButton.PRIMARY )
      startVertical();
  }

  /**************************************** startRowDrop *****************************************/
  public boolean startRowDrop( MouseEvent event, RowDropHandler handler )
  {
    // capture the custom press without normalizing its selection
    if ( m_dropView != null )
      return false;

    extractDetails( event );
    var view = m_view;
    var selection = view.getSelection();
    var rows = selection.getSelectedRows();
    if ( rows != null && rows.size() != 0 && !selection.areAllVisibleRowsSelected() )
      m_dropSelection = captureRows( view.getRowsAxis(), Arrays.stream( rows.toSortedArray() ).boxed().toList() );

    m_dropView = view;
    m_dropHandler = handler;
    m_targetRow = TableAxis.INVALID;
    return true;
  }

  /**************************************** handleDragged ****************************************/
  @Override
  public void handleDragged( MouseEvent event )
  {
    // only the legacy path uses the current shared pointer state
    if ( m_dropView != null )
      return;

    // user changing insert point
    m_x = (int) event.getX();
    m_y = (int) event.getY();
    checkScrollingY();
    dragVertical( m_y );
    m_mouseCell.setXY( m_x, m_y, false );
  }

  /***************************************** dragRowDrop *****************************************/
  public boolean dragRowDrop( MouseEvent event, Consumer<List<Integer>> showPreview )
  {
    // update the custom gesture using the pointer and view that own it
    var view = m_dropView;
    if ( event.getSource() != view || m_dropSelection == null )
      return true;

    m_dropY = (int) event.getY();
    if ( !m_dropDragged )
    {
      if ( hasStaleRowDrop( view ) )
        return false;
      m_dropDragged = true;

      // the callback may change the data or detach the view, cancelling the gesture
      var preview = m_dropHandler.previewRows( m_dropSelection.viewRows() );
      if ( !ownsRowDrop( view ) )
        return false;
      if ( !preview.isEmpty() )
      {
        m_preview = captureRows( view.getRowsAxis(), preview );
        showPreview.accept( m_preview.viewRows() );
      }
    }

    checkScrollingY( view, m_dropY );

    // a scroll notification can commit an edit that cancels the gesture
    if ( !ownsRowDrop( view ) )
    {
      view.getVerticalScrollBar().stopAnimationStartEnd();
      return false;
    }
    updateDropMarker();
    view.getMouseCell().setXY( (int) event.getX(), m_dropY, false );
    return true;
  }

  /*************************************** handleReleased ****************************************/
  @Override
  public void handleReleased( MouseEvent event )
  {
    // finish the custom gesture before entering the built-in command path
    if ( m_dropView == null )
    {
      end();
      return;
    }
    if ( event.getSource() != m_dropView )
      return;

    var view = m_dropView;
    var handler = m_dropHandler;
    var rows = m_dropSelection;
    int target = m_targetRow;
    boolean after = m_afterTarget;
    boolean valid = !hasStaleRowDrop( view ) && view.getRowsAxis().isVisible( target );

    // clear ownership and feedback before application code can change the view
    clearRowDrop();
    if ( valid )
    {
      var drop = new RowDrop( rows.viewRows(), after ? target + 1 : target, target, after );
      var command = handler.handleDrop( drop );
      if ( command != null && !view.getUndoStack().push( command ) )
        throw new IllegalStateException( "Row drop handler returned an invalid undo command" );
    }
  }

  /**************************************** ownsRowDrop ******************************************/
  public boolean ownsRowDrop( TableView view )
  {
    // check ownership of the shared cursor's custom gesture
    return view == m_dropView;
  }

  /*************************************** hasStaleRowDrop ***************************************/
  public boolean hasStaleRowDrop( TableView view )
  {
    // only check mappings for the view that captured eligible source rows
    if ( !ownsRowDrop( view ) || m_dropSelection == null )
      return false;

    var axis = view.getRowsAxis();
    return mappingChanged( axis, m_dropSelection ) || mappingChanged( axis, m_preview )
        || m_targetRow != TableAxis.INVALID && axis.getDataIndex( m_targetRow ) != m_targetDataRow;
  }

  /***************************************** captureRows *****************************************/
  private RowSnapshot captureRows( TableAxis axis, List<Integer> suppliedRows )
  {
    // record the original mapping of strictly ascending body rows, including hidden rows
    var rows = List.copyOf( suppliedRows );
    int[] dataRows = new int[rows.size()];
    int previous = TableAxis.HEADER;
    for ( int index = 0; index < dataRows.length; index++ )
    {
      int row = rows.get( index );
      if ( row <= previous || row >= axis.getCount() )
        throw new IllegalArgumentException( "Row drop rows must be distinct, ascending view indexes" );
      dataRows[index] = axis.getDataIndex( row );
      previous = row;
    }
    return new RowSnapshot( rows, dataRows );
  }

  /**************************************** mappingChanged ***************************************/
  private boolean mappingChanged( TableAxis axis, RowSnapshot snapshot )
  {
    // compare only the captured rows so an unrelated remapping can leave the drag active
    if ( snapshot == null )
      return false;
    var rows = snapshot.viewRows();
    for ( int index = 0; index < rows.size(); index++ )
      if ( axis.getDataIndex( rows.get( index ) ) != snapshot.dataRows()[index] )
        return true;
    return false;
  }

  /**************************************** clearRowDrop *****************************************/
  public void clearRowDrop()
  {
    // release ownership before removing the marker and stopping edge scrolling
    var view = m_dropView;
    m_dropView = null;
    m_dropHandler = null;
    m_dropSelection = null;
    m_preview = null;
    m_dropDragged = false;
    m_targetRow = TableAxis.INVALID;
    view.remove( m_line );
    view.getVerticalScrollBar().stopAnimationStartEnd();
  }

  /**************************************** tableModified ****************************************/
  @Override
  public void tableModified()
  {
    // update legacy feedback when the table scrolls during a built-in drag
    if ( m_dropView == null )
    {
      checkSelectPosition();
      dragVertical( m_y );
    }
  }

  /**************************************** refreshRowDrop ****************************************/
  public boolean refreshRowDrop( TableView view )
  {
    // refresh only the view that owns the custom primary gesture
    if ( !ownsRowDrop( view ) )
      return false;
    if ( m_dropDragged )
      updateDropMarker();
    return true;
  }

  /*************************************** updateDropMarker ***************************************/
  private void updateDropMarker()
  {
    // find the visible row at the pointer, clamped to the body viewport
    var view = m_dropView;
    var axis = view.getRowsAxis();
    int top = view.getHeaderHeight();
    int bottom = (int) view.getCanvas().getHeight();
    int y = Utils.clamp( m_dropY, top, bottom );

    // at a hidden run's exact boundary, the axis resolves a hidden hit to the next visible row
    int row = top < bottom ? axis.getVisible( view.getRowIndex( y ) ) : TableAxis.INVALID;
    if ( row != TableAxis.INVALID && view.getRowStartY( row ) == bottom )
      row = axis.getPreviousVisible( row ); // the row that starts at the bottom is outside the viewport

    if ( row != TableAxis.INVALID )
    {
      int upper = view.getRowStartY( row );
      int lower = view.getRowStartY( row + 1 );

      // use the nearest edge within the viewport, preferring the lower edge on a midpoint tie
      boolean after = upper < top || ( lower <= bottom && y - upper >= lower - y );
      int edge = after ? lower : upper;
      if ( upper < bottom && lower > top && top <= edge && edge <= bottom )
      {
        m_targetRow = row;
        m_targetDataRow = axis.getDataIndex( row );
        m_afterTarget = after;
        prepareVerticalMarker( view );
        m_line.setStartY( edge );
        m_line.setEndY( edge );
        if ( !view.contains( m_line ) )
          view.add( m_line );
        return;
      }
    }

    // suppress the marker without ending a drag that can still reach a visible edge
    m_targetRow = TableAxis.INVALID;
    view.remove( m_line );
  }
}
