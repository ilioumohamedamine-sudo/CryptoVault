import java.sql.*;
public class Q {
    public static void main(String[] a) throws Exception {
        String url = "jdbc:mariadb://localhost:3306/cryptovault_db?useSSL=false&allowPublicKeyRetrieval=true";
        try (Connection c = DriverManager.getConnection(url, "root", "");
             Statement s = c.createStatement()) {
            if (a.length > 0 && a[0].equals("-f")) {
                try (var r = s.executeQuery(a[1])) {
                    ResultSetMetaData m = r.getMetaData();
                    int n = m.getColumnCount();
                    while (r.next()) {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 1; i <= n; i++) sb.append(m.getColumnLabel(i)).append('=').append(r.getString(i)).append(" | ");
                        System.out.println(sb);
                    }
                }
            } else {
                for (String sql : a) System.out.println(s.executeUpdate(sql) + " rows <- " + sql.substring(0, Math.min(60, sql.length())));
            }
        }
    }
}
