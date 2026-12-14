package bt.conference.service;

import bt.conference.dto.RegisterUserRequest;
import bt.conference.dto.UpdateUserRequest;
import bt.conference.entity.Login;
import bt.conference.entity.UserDetail;
import bt.conference.serviceinterface.IUserService;
import com.fierhub.database.service.DbManager;
import com.fierhub.model.UserSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.util.Date;
import java.util.List;

@Service
public class UserService implements IUserService {
    @Autowired
    DbManager dbManager;
    @Autowired
    UsersService usersService;
    @Autowired
    UserSession userSession;

    public List<UserDetail> getAllUserService() throws Exception {
        return dbManager.get(UserDetail.class);
    }


    public void registerUserService(RegisterUserRequest request) throws Exception {
        usersService.registerUser(request);
    }

    public String deleteUserService(Long userId) throws Exception {
        if (userId == null || userId <= 0)
            throw new Exception("User id is required");

        var result = dbManager.queryRaw("select * from login where userId = " + userId, Login.class);
        if (result == null)
            throw new Exception("User not found");

        Date utilDate = new Date();
        var date = new Timestamp(utilDate.getTime());
        result.setIsActive(false);
        result.setUpdatedBy(Long.parseLong(userSession.getUserId()));
        result.setUpdatedOn(date);
        dbManager.save(result);

        return "User deleted successfully";
    }

    public void updateUserService(UpdateUserRequest request) throws Exception {
        usersService.updateUser(request);
    }
}
