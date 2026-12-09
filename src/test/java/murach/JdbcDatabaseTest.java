package murach;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import org.junit.jupiter.api.Test;

import murach.data.ConnectionPool;
import murach.data.DBUtil;
import murach.sql.SQLUtil;

class JdbcDatabaseTest {

    @Test
    void testSelectAndInsertViaSqlGatewayFlow() throws Exception {
        ConnectionPool pool = ConnectionPool.getInstance();
        Connection conn = pool.getConnection();
        assertNotNull(conn);

        Statement st = null;
        ResultSet rs = null;
        try {
            st = conn.createStatement();

            int inserted = st.executeUpdate(
                    "INSERT INTO User (Email, FirstName, LastName) "
                    + "VALUES ('mike@murach.com', 'Mike', 'Murach')");
            assertEquals(1, inserted);

            rs = st.executeQuery("SELECT UserID, Email, FirstName, LastName FROM User ORDER BY UserID");
            String html = SQLUtil.getHtmlTable(rs);
            assertTrue(html.startsWith("<table>"));
            assertTrue(html.endsWith("</table>"));
            assertTrue(html.contains("jsmith@gmail.com"));
            assertTrue(html.contains("mike@murach.com"));

            int deleted = st.executeUpdate("DELETE FROM User WHERE Email = 'mike@murach.com'");
            assertEquals(1, deleted);
        } finally {
            DBUtil.closeResultSet(rs);
            DBUtil.closeStatement(st);
            pool.freeConnection(conn);
        }
    }
}
