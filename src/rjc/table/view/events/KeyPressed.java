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

package rjc.table.view.events;

import javafx.event.EventHandler;
import javafx.scene.input.KeyEvent;
import rjc.table.Utils;
import rjc.table.view.TableView;
import rjc.table.view.action.Content;
import rjc.table.view.action.Zoom;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/************************ Handles keyboard pressed events for table-view *************************/
/*************************************************************************************************/

public class KeyPressed implements EventHandler<KeyEvent>
{
  private TableView m_view;
  private boolean   m_shift;
  private boolean   m_ctrl;
  private boolean   m_alt;

  /******************************************* handle ********************************************/
  @Override
  public void handle( KeyEvent event )
  {
    // handle table commands and let unused key presses reach the containing application
    m_view = (TableView) event.getSource();
    m_shift = event.isShiftDown();
    m_ctrl = event.isControlDown();
    m_alt = event.isAltDown();
    m_view.getStatus().clear();

    // handle navigation, editing and function keys
    if ( !m_alt )
      switch ( event.getCode() )
      {
        case RIGHT: // right -> arrow key
        case KP_RIGHT:
          event.consume();
          moveRight();
          return;

        case LEFT: // left <- arrow key
        case KP_LEFT:
          event.consume();
          moveLeft();
          return;

        case DOWN: // down arrow key
        case KP_DOWN:
          event.consume();
          moveDown();
          return;

        case UP: // up arrow key
        case KP_UP:
          event.consume();
          moveUp();
          return;

        case PAGE_DOWN: // page down key
          event.consume();
          pageDown();
          return;

        case PAGE_UP: // page up key
          event.consume();
          pageUp();
          return;

        case HOME: // home key - navigate to left-most visible column
          event.consume();
          moveHome();
          return;

        case END: // end key - navigate to right-most visible column
          event.consume();
          moveEnd();
          return;

        case DELETE: // delete key - delete selected cells content
          event.consume();
          Content.delete( m_view );
          return;

        case TAB:
        case ENTER:
          // keep focus in the table so KeyTyped can move between cells
          event.consume();
          return;

        case F2: // F2 key - open cell editor with current focus cell contents
          event.consume();
          m_view.openEditor( m_view.getFocusCell().getData() );
          return;

        case F5: // F5 key - redraw table
          event.consume();
          m_view.redraw();
          return;

        case F12: // F12 key - breakpoint
          event.consume();
          Utils.trace( "Breakpoint" );
          return;

        default:
          break;
      }

    // handle control keys
    if ( m_ctrl && !m_alt )
      switch ( event.getCode() )
      {
        case A: // select whole table (Ctrl-A)
          event.consume();
          m_view.getSelection().selectAll();
          return;

        case Z: // undo command (Ctrl-Z)
          event.consume();
          m_view.getUndoStack().undo();
          return;

        case Y: // redo command (Ctrl-Y)
          event.consume();
          m_view.getUndoStack().redo();
          return;

        case MINUS: // zoom out (Ctrl-minus)
        case SUBTRACT:
          event.consume();
          Zoom.setZoom( m_view, m_view.getZoom().get() / Math.pow( 2.0, 1.0 / 16.0 ) );
          return;

        case EQUALS: // zoom in (Ctrl-plus)
        case ADD:
          event.consume();
          Zoom.setZoom( m_view, m_view.getZoom().get() * Math.pow( 2.0, 1.0 / 16.0 ) );
          return;

        case DIGIT0: // reset zoom 1:1 (Ctrl-0)
        case NUMPAD0:
          event.consume();
          Zoom.setZoom( m_view, 1.0 );
          return;

        default:
          break;
      }

  }

  /************************************* checkSelectToFocus **************************************/
  private void checkSelectToFocus()
  {
    // does new selection need to be started
    if ( !m_shift )
    {
      m_view.getSelectCell().setPosition( m_view.getFocusCell() );
      m_view.getSelection().clear();

      // retain the focus selection when a boundary move emits no position change
      m_view.getSelection().select();
    }
  }

  /************************************* checkFocusToSelect **************************************/
  private void checkFocusToSelect()
  {
    // does focus need to be moved to select
    if ( !m_shift )
      m_view.getFocusCell().setPosition( m_view.getSelectCell() );
  }

  /****************************************** moveRight ******************************************/
  private void moveRight()
  {
    // move selected and focus cell position right
    checkSelectToFocus();
    if ( m_ctrl )
      m_view.getSelectCell().moveRightEdge();
    else
      m_view.getSelectCell().moveRight();
    checkFocusToSelect();
  }

  /****************************************** moveLeft *******************************************/
  private void moveLeft()
  {
    // move selected and focus cell position left
    checkSelectToFocus();
    if ( m_ctrl )
      m_view.getSelectCell().moveLeftEdge();
    else
      m_view.getSelectCell().moveLeft();
    checkFocusToSelect();
  }

  /****************************************** moveDown *******************************************/
  private void moveDown()
  {
    // move selected and focus cell position down
    checkSelectToFocus();
    if ( m_ctrl )
      m_view.getSelectCell().moveBottom();
    else
      m_view.getSelectCell().moveDown();
    checkFocusToSelect();
  }

  /******************************************* moveUp ********************************************/
  private void moveUp()
  {
    // move selected and focus cell position up
    checkSelectToFocus();
    if ( m_ctrl )
      m_view.getSelectCell().moveTop();
    else
      m_view.getSelectCell().moveUp();
    checkFocusToSelect();
  }

  /****************************************** pageDown *******************************************/
  private void pageDown()
  {
    // scroll table down one page
    checkSelectToFocus();
    var scrollbar = m_view.getVerticalScrollBar();
    scrollbar.finishAnimation();
    int value = (int) scrollbar.getValue();

    if ( scrollbar.isVisible() && value < scrollbar.getMax() )
    {
      // bottom of table not visible
      var axis = m_view.getRowsAxis();
      int header = m_view.getHeaderHeight();
      int height = (int) m_view.getCanvas().getHeight();
      int newTopRow = m_view.getRowIndex( height + 1 );

      // ensure scroll down at least one row
      if ( newTopRow == m_view.getRowIndex( header ) )
        newTopRow = axis.getNextVisible( newTopRow );
      int newValue = newTopRow < TableAxis.AFTER ? axis.getPixelStart( newTopRow, 0 ) - header
          : (int) scrollbar.getMax();

      // determine new position for select cell
      m_view.getSelectCell().moveToVisible();
      int row = m_view.getSelectCell().getRow();
      int selectY = ( m_view.getRowStartY( row ) + m_view.getRowStartY( row + 1 ) ) / 2 + height - header;
      int newRow = m_view.getRowIndex( selectY );
      if ( newRow < TableAxis.AFTER )
        m_view.getSelectCell().setRow( newRow );
      else
        m_view.getSelectCell().setRow( axis.getLastVisible() );

      // scroll down
      checkFocusToSelect();
      scrollbar.laterScrollToValue( newValue );
    }
    else
    {
      // bottom of table already visible so move to last row
      m_view.getSelectCell().moveBottom();
      checkFocusToSelect();
    }
  }

  /******************************************* pageUp ********************************************/
  private void pageUp()
  {
    // scroll table up one page
    checkSelectToFocus();
    var scrollbar = m_view.getVerticalScrollBar();
    scrollbar.finishAnimation();
    int value = (int) scrollbar.getValue();

    if ( scrollbar.isVisible() && value > scrollbar.getMin() )
    {
      // top of table not visible
      var axis = m_view.getRowsAxis();
      int height = (int) m_view.getCanvas().getHeight();
      int header = m_view.getHeaderHeight();
      int oldTop = m_view.getRowIndex( header );
      int newValue = Utils.clamp( value - height + header, (int) scrollbar.getMin(), (int) scrollbar.getMax() );
      m_view.getSelectCell().moveToVisible();
      int row = m_view.getSelectCell().getRow();
      int selectY = ( m_view.getRowStartY( row ) + m_view.getRowStartY( row + 1 ) ) / 2;
      scrollbar.setValue( newValue );
      int newTop = m_view.getRowIndex( header );
      if ( m_view.getRowStartY( newTop ) < header )
        newTop = axis.getNextVisible( newTop );

      // ensure scroll up at least one row
      if ( oldTop == newTop )
        newTop = axis.getPreviousVisible( newTop );
      newValue = axis.getPixelStart( newTop, 0 ) - header;

      // determine new position for select cell
      int newRow = m_view.getRowIndex( selectY );
      m_view.getSelectCell().setRow( newRow );
      scrollbar.setValue( value );

      // scroll up
      checkFocusToSelect();
      scrollbar.laterScrollToValue( newValue );
    }
    else
    {
      // top of table already visible so move to first row
      m_view.getSelectCell().moveTop();
      checkFocusToSelect();
    }
  }

  /****************************************** moveHome *******************************************/
  private void moveHome()
  {
    // move selected and focus cell position home (left edge)
    checkSelectToFocus();
    m_view.getSelectCell().moveLeftEdge();

    if ( m_ctrl )
      m_view.getSelectCell().moveTop();
    checkFocusToSelect();
  }

  /****************************************** moveEnd ********************************************/
  private void moveEnd()
  {
    // move selected and focus cell position end (right edge)
    checkSelectToFocus();
    m_view.getSelectCell().moveRightEdge();

    if ( m_ctrl )
      m_view.getSelectCell().moveBottom();
    checkFocusToSelect();
  }

}
