package com.example.classmgmt.classmanage.mapper;

import com.example.classmgmt.classmanage.entity.ClassSummary;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ClassMapper {
    @Select("""
        SELECT c.id, c.name, c.description, COUNT(m.user_id) AS memberCount
        FROM class_info c LEFT JOIN class_member m ON m.class_id = c.id
        WHERE c.id IN (12, 13)
        GROUP BY c.id, c.name, c.description
        ORDER BY c.id
        """)
    List<ClassSummary> findDemoClasses();
}
