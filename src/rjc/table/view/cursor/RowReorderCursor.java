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
  private int[]          m_dropSelection; // sorted view rows captured on press, null if ineligible
  private boolean        m_dropDragged;   // whether a primary drag event has arrived
  private int            m_dropY;         // latest pointer position for scroll updates
  private int            m_targetRow;     // visible row whose edge is displayed, or invalid
  private boolean        m_afterTarget;   // whether the marker is on the lower edge

  /**************************************** constructor ******************************************/
  public RowReorderCursor( String imageFile, int xHotspot, int yHotspot )
  {
    super( imageFile, xHotspot, yHotspot );
  }

  /**************************************** handlePressed ****************************************/
  @Override
  public void handlePressed( MouseEvent event )
  {
    // capture the press unless another view already owns the custom row gesture
    if ( m_dropView != null )
      return;
    extractDetails( event );
    m_view.requestFocus();

    // if primary mouse button not pressed, don't do anything else
    if ( m_button != MouseButton.PRIMARY )
      return;

    // capture the handler and selection without normalizing the custom selection
    var handler = m_view.getRowDropHandler();
    if ( handler == null )
    {
      startVertical();
      return;
    }

    m_dropView = m_view;
    m_dropHandler = handler;
    m_targetRow = TableAxis.INVALID;
    var selection = m_view.getSelection();
    var rows = selection.getSelectedRows();
    if ( rows != null && rows.size() != 0 && !selection.areAllVisibleRowsSelected() )
      m_dropSelection = rows.toSortedArray();
  }

  /**************************************** handleDragged ****************************************/
  @Override
  public void handleDragged( MouseEvent event )
  {
    // update the custom gesture using the pointer and view that own it
    if ( m_dropView != null )
    {
      if ( event.getSource() == m_dropView && m_dropSelection != null )
      {
        m_dropDragged = true;
        m_dropY = (int) event.getY();
        checkScrollingY( m_dropView, m_dropY );
        updateDropMarker();
        m_dropView.getMouseCell().setXY( (int) event.getX(), m_dropY, false );
      }
      return;
    }

    // user changing insert point
    m_x = (int) event.getX();
    m_y = (int) event.getY();
    checkScrollingY();
    dragVertical( m_y );
    m_mouseCell.setXY( m_x, m_y, false );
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

    // clear ownership and feedback before application code can change the view
    m_dropView = null;
    m_dropHandler = null;
    m_dropSelection = null;
    m_dropDragged = false;
    m_targetRow = TableAxis.INVALID;
    view.remove( m_line );
    view.getVerticalScrollBar().stopAnimationStartEnd();

    if ( view.getRowsAxis().isVisible( target ) )
    {
      var drop = new RowDrop( Arrays.stream( rows ).boxed().toList(), after ? target + 1 : target, target, after );
      var command = handler.handleDrop( drop );
      if ( command != null && !view.getUndoStack().push( command ) )
        throw new IllegalStateException( "Row drop handler returned an invalid undo command" );
    }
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
    if ( view != m_dropView )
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
