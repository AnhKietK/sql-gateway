package murach;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import org.junit.jupiter.api.Test;

import murach.business.User;
import murach.data.ConnectionPool;
import murach.data.DBUtil;
import murach.data.UserDB;
import murach.sql.SQLUtil;

class JdbcDatabaseTest {

    @Test
    void testUserDbCrudLifecycle() {
        String testEmail = "test.ch12@murach.com";
        User existing = UserDB.selectUser(testEmail);
        if (existing != null) {
            UserDB.delete(existing);
        }

        assertFalse(UserDB.emailExists(testEmail));
        assertTrue(UserDB.emailExists("jsmith@gmail.com"));

        User user = new User("Test", "User", testEmail);
        assertEquals(1, UserDB.insert(user));
        assertTrue(UserDB.emailExists(testEmail));

        User fetched = UserDB.selectUser(testEmail);
        assertNotNull(fetched);
        assertEquals("Test", fetched.getFirstName());

        fetched.setFirstName("Updated");
        assertEquals(1, UserDB.update(fetched));
        assertEquals("Updated", UserDB.selectUser(testEmail).getFirstName());

        assertEquals(1, UserDB.delete(fetched));
        assertFalse(UserDB.emailExists(testEmail));
    }

    @Test
    void testSqlUtilGetHtmlTable() throws Exception {
        ConnectionPool pool = ConnectionPool.getInstance();
        Connection conn = pool.getConnection();
        assertNotNull(conn);

        Statement st = null;
        ResultSet rs = null;
        try {
            st = conn.createStatement();
            rs = st.executeQuery("SELECT UserID, Email, FirstName, LastName FROM User ORDER BY UserID");
            String html = SQLUtil.getHtmlTable(rs);
            assertTrue(html.startsWith("<table>"));
            assertTrue(html.endsWith("</table>"));
            assertTrue(html.contains("jsmith@gmail.com"));
        } finally {
            DBUtil.closeResultSet(rs);
            DBUtil.closeStatement(st);
            pool.freeConnection(conn);
        }
    }
}
